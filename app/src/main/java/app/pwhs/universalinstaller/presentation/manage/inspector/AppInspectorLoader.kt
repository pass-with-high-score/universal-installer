package app.pwhs.universalinstaller.presentation.manage.inspector

import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.res.XmlResourceParser
import android.os.Build
import app.pwhs.universalinstaller.domain.certs.OfficialCertContributor
import app.pwhs.universalinstaller.domain.trust.ApkTrustIntelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Locale
import java.util.zip.ZipFile

object AppInspectorLoader {

    private val BIT_64_ABIS = setOf("arm64-v8a", "x86_64")
    private val BIT_32_ABIS = setOf("armeabi-v7a", "armeabi", "x86")
    private val BOOT_ACTIONS = setOf(
        "android.intent.action.BOOT_COMPLETED",
        "android.intent.action.LOCKED_BOOT_COMPLETED",
        "android.intent.action.QUICKBOOT_POWERON",
    )

    suspend fun load(context: Context, packageName: String): AppInspectorUiState = withContext(Dispatchers.IO) {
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
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull() ?: return@withContext AppInspectorUiState(
            isLoading = false,
            error = "Package not found: $packageName",
        )

        val appInfo = pkgInfo.applicationInfo ?: return@withContext AppInspectorUiState(
            isLoading = false,
            error = "ApplicationInfo unavailable for $packageName",
        )

        val splits = collectSplits(appInfo)
        val abis = detectAbis(appInfo, splits)
        val is32BitOnly = abis.isNotEmpty() && abis.none { it in BIT_64_ABIS } && abis.any { it in BIT_32_ABIS }

        var installer: String? = null
        var initiating: String? = null
        var originating: String? = null
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val info = pm.getInstallSourceInfo(packageName)
                installer = info.installingPackageName
                initiating = info.initiatingPackageName
                originating = info.originatingPackageName
            } else {
                @Suppress("DEPRECATION")
                installer = pm.getInstallerPackageName(packageName)
            }
        }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }

        val minSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) appInfo.minSdkVersion else 0
        val compileSdk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) appInfo.compileSdkVersion else 0

        val overview = AppTechnicalOverview(
            appName = appInfo.loadLabel(pm).toString(),
            packageName = packageName,
            versionName = pkgInfo.versionName ?: "",
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = appInfo.targetSdkVersion,
            compileSdk = compileSdk,
            uid = appInfo.uid,
            isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            enabled = appInfo.enabled,
            abis = abis,
            is32BitOnly = is32BitOnly,
            sourceDir = appInfo.sourceDir.orEmpty(),
            dataDir = appInfo.dataDir.orEmpty(),
            totalApkBytes = splits.sumOf { it.sizeBytes },
            firstInstallTime = pkgInfo.firstInstallTime,
            lastUpdateTime = pkgInfo.lastUpdateTime,
            installerPackage = installer,
            initiatingPackage = initiating,
            originatingPackage = originating,
        )

        val certs = extractCertificates(pkgInfo, installer == OfficialCertContributor.PLAY_STORE_INSTALLER)
        val manifestData = parseManifestMetadata(context, packageName)
        val components = collectComponents(context, pm, packageName, pkgInfo, manifestData.bootReceivers)
        val manifestFlags = ManifestSecurityFlags(
            isDebuggable = (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            allowBackup = (appInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0,
            usesCleartextTraffic = (appInfo.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0,
            isTestOnly = (appInfo.flags and ApplicationInfo.FLAG_TEST_ONLY) != 0,
            hasNetworkSecurityConfig = manifestData.hasNetworkSecurityConfig,
            extractNativeLibs = (appInfo.flags and ApplicationInfo.FLAG_EXTRACT_NATIVE_LIBS) != 0,
        )

        AppInspectorUiState(
            isLoading = false,
            overview = overview,
            splits = splits,
            certificates = certs,
            components = components,
            deepLinks = manifestData.deepLinks,
            manifestFlags = manifestFlags,
        )
    }

    private fun collectSplits(appInfo: ApplicationInfo): List<SplitApkItem> {
        val result = mutableListOf<SplitApkItem>()
        val basePath = appInfo.sourceDir
        if (!basePath.isNullOrBlank()) {
            val file = File(basePath)
            result.add(
                SplitApkItem(
                    name = file.name.ifBlank { "base.apk" },
                    path = basePath,
                    sizeBytes = runCatching { file.length() }.getOrDefault(0L),
                    category = SplitCategory.Base,
                )
            )
        }
        val splitDirs = appInfo.splitSourceDirs ?: return result
        val splitNames = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) appInfo.splitNames else null
        splitDirs.forEachIndexed { idx, path ->
            val file = File(path)
            val label = splitNames?.getOrNull(idx)?.takeIf { it.isNotBlank() } ?: file.name
            result.add(
                SplitApkItem(
                    name = label,
                    path = path,
                    sizeBytes = runCatching { file.length() }.getOrDefault(0L),
                    category = classifySplit(label),
                )
            )
        }
        return result
    }

    internal fun classifySplit(name: String): SplitCategory {
        val lower = name.lowercase(Locale.US)
        return when {
            lower.contains("arm64") || lower.contains("armeabi") || lower.contains("x86") -> SplitCategory.Abi
            lower.contains("dpi") -> SplitCategory.Density
            Regex("config\\.[a-z]{2}(_[a-z]{2})?").containsMatchIn(lower) -> SplitCategory.Language
            else -> SplitCategory.Feature
        }
    }

    internal fun detectAbis(appInfo: ApplicationInfo, splits: List<SplitApkItem>): List<String> {
        val found = linkedSetOf<String>()
        for (split in splits) {
            runCatching {
                ZipFile(split.path).use { zip ->
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val name = entries.nextElement().name
                        if (name.startsWith("lib/") && name.endsWith(".so")) {
                            val abi = name.removePrefix("lib/").substringBefore('/')
                            if (abi.isNotBlank()) found.add(abi)
                        }
                    }
                }
            }
        }
        if (found.isEmpty() && !appInfo.nativeLibraryDir.isNullOrBlank()) {
            val dirName = File(appInfo.nativeLibraryDir).name.lowercase(Locale.US)
            when (dirName) {
                "arm64" -> found.add("arm64-v8a")
                "arm" -> found.add("armeabi-v7a")
                "x86_64" -> found.add("x86_64")
                "x86" -> found.add("x86")
            }
        }
        return found.toList()
    }

    internal fun extractCertificates(pkgInfo: PackageInfo, isPlayStore: Boolean): List<CertificateInfo> {
        val rawSigners: List<ByteArray>
        var hasLineage = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = pkgInfo.signingInfo
            hasLineage = signingInfo?.hasMultipleSigners() == true ||
                (signingInfo?.signingCertificateHistory?.size ?: 0) > 1
            rawSigners = signingInfo?.apkContentsSigners?.map { it.toByteArray() }
                ?: signingInfo?.signingCertificateHistory?.map { it.toByteArray() }
                ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            rawSigners = pkgInfo.signatures?.map { it.toByteArray() } ?: emptyList()
        }

        val factory = CertificateFactory.getInstance("X.509")
        return rawSigners.mapNotNull { raw ->
            runCatching {
                val cert = factory.generateCertificate(ByteArrayInputStream(raw)) as X509Certificate
                val sha256 = digestHex("SHA-256", raw)
                val sha1 = digestHex("SHA-1", raw)
                val md5 = digestHex("MD5", raw)
                val subject = cert.subjectX500Principal?.name.orEmpty()
                val issuer = cert.issuerX500Principal?.name.orEmpty()
                val isDebug = subject.contains("CN=Android Debug", ignoreCase = true) ||
                    issuer.contains("CN=Android Debug", ignoreCase = true)
                CertificateInfo(
                    sha256 = sha256,
                    sha1 = sha1,
                    md5 = md5,
                    subject = subject,
                    issuer = issuer,
                    serialNumber = cert.serialNumber.toString(16).uppercase(Locale.US),
                    sigAlgName = cert.sigAlgName.orEmpty(),
                    validFromMillis = cert.notBefore?.time ?: 0L,
                    validUntilMillis = cert.notAfter?.time ?: 0L,
                    isDebugCert = isDebug,
                    hasSigningLineage = hasLineage,
                    isPlayStoreInstalled = isPlayStore,
                    communityVote = ApkTrustIntelStore.getSubmittedVote(sha256),
                )
            }.getOrNull()
        }
    }

    internal fun digestHex(algorithm: String, bytes: ByteArray): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    internal fun collectComponents(
        context: Context,
        pm: PackageManager,
        packageName: String,
        pkgInfo: PackageInfo,
        bootReceivers: Set<String>,
    ): List<AppComponentItem> {
        val items = mutableListOf<AppComponentItem>()
        fun addList(list: Array<out ComponentInfo>?, type: ComponentType, permOf: (ComponentInfo) -> String?) {
            list?.forEach { info ->
                val state = runCatching {
                    pm.getComponentEnabledSetting(ComponentName(packageName, info.name))
                }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                val effectiveEnabled = when (state) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
                    else -> info.enabled
                }
                items.add(
                    AppComponentItem(
                        className = info.name,
                        shortName = info.name.removePrefix(packageName).ifBlank { info.name },
                        label = runCatching { info.loadLabel(pm).toString() }.getOrDefault(""),
                        packageName = packageName,
                        type = type,
                        exported = info.exported,
                        enabled = effectiveEnabled,
                        permission = permOf(info),
                        isBootReceiver = type == ComponentType.Receiver && info.name in bootReceivers,
                        libraryTag = InspectorRuleCatalog.matchComponent(context, info.name),
                    )
                )
            }
        }
        addList(pkgInfo.activities, ComponentType.Activity) { (it as? android.content.pm.ActivityInfo)?.permission }
        addList(pkgInfo.services, ComponentType.Service) { (it as? android.content.pm.ServiceInfo)?.permission }
        addList(pkgInfo.receivers, ComponentType.Receiver) { (it as? android.content.pm.ActivityInfo)?.permission }
        addList(pkgInfo.providers, ComponentType.Provider) { (it as? android.content.pm.ProviderInfo)?.readPermission }
        return items
            .distinctBy { it.type to it.className }
            .sortedWith(compareBy<AppComponentItem> { it.type.ordinal }.thenBy { it.shortName.lowercase(Locale.US) })
    }

    private data class ManifestParsedData(
        val deepLinks: List<DeepLinkInfo>,
        val bootReceivers: Set<String>,
        val hasNetworkSecurityConfig: Boolean,
    )

    private fun parseManifestMetadata(context: Context, packageName: String): ManifestParsedData {
        val deepLinks = mutableListOf<DeepLinkInfo>()
        val bootReceivers = mutableSetOf<String>()
        var hasNetworkSecurityConfig = false
        runCatching {
            val pkgContext = context.createPackageContext(packageName, 0)
            val parser: XmlResourceParser = pkgContext.assets.openXmlResourceParser("AndroidManifest.xml")
            parser.use { xml ->
                var currentComponent: String? = null
                var currentTag: String? = null
                var inIntentFilter = false
                val schemes = mutableListOf<String>()
                val hosts = mutableListOf<String>()
                val paths = mutableListOf<String>()

                var event = xml.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            when (xml.name) {
                                "application" -> {
                                    hasNetworkSecurityConfig =
                                        xml.getAttributeValue("http://schemas.android.com/apk/res/android", "networkSecurityConfig") != null
                                }
                                "activity", "activity-alias", "receiver" -> {
                                    currentTag = xml.name
                                    val rawName = xml.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                                    currentComponent = resolveClassName(packageName, rawName)
                                }
                                "intent-filter" -> {
                                    inIntentFilter = true
                                    schemes.clear()
                                    hosts.clear()
                                    paths.clear()
                                }
                                "action" -> if (inIntentFilter && currentTag == "receiver") {
                                    val action = xml.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                                    val comp = currentComponent
                                    if (action in BOOT_ACTIONS && comp != null) {
                                        bootReceivers.add(comp)
                                    }
                                }
                                "data" -> if (inIntentFilter && (currentTag == "activity" || currentTag == "activity-alias")) {
                                    val ns = "http://schemas.android.com/apk/res/android"
                                    xml.getAttributeValue(ns, "scheme")?.takeIf { it.isNotBlank() }?.let { schemes.add(it) }
                                    xml.getAttributeValue(ns, "host")?.takeIf { it.isNotBlank() }?.let { hosts.add(it) }
                                    val path = xml.getAttributeValue(ns, "path")
                                        ?: xml.getAttributeValue(ns, "pathPrefix")
                                        ?: xml.getAttributeValue(ns, "pathPattern")
                                    path?.takeIf { it.isNotBlank() }?.let { paths.add(it) }
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            when (xml.name) {
                                "intent-filter" -> {
                                    val comp = currentComponent
                                    if (schemes.isNotEmpty() && comp != null) {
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
                                                    deepLinks.add(
                                                        DeepLinkInfo(
                                                            activityName = comp,
                                                            uriPattern = uri,
                                                            scheme = scheme,
                                                            host = host,
                                                            path = path,
                                                        )
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    inIntentFilter = false
                                }
                                "activity", "activity-alias", "receiver" -> {
                                    currentComponent = null
                                    currentTag = null
                                }
                            }
                        }
                    }
                    event = xml.next()
                }
            }
        }
        return ManifestParsedData(
            deepLinks = deepLinks.distinctBy { "${it.activityName}|${it.uriPattern}" },
            bootReceivers = bootReceivers,
            hasNetworkSecurityConfig = hasNetworkSecurityConfig,
        )
    }

    internal fun resolveClassName(packageName: String, raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return when {
            raw.startsWith(".") -> "$packageName$raw"
            !raw.contains(".") -> "$packageName.$raw"
            else -> raw
        }
    }
}
