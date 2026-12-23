package app.pwhs.universalinstaller.presentation.manage.inspector

enum class InspectorTab(val index: Int) {
    Overview(0),
    Security(1),
    Signature(2),
    Components(3),
    Manifest(4),
}

data class ApkSizeBreakdown(
    val dexBytes: Long = 0L,
    val nativeBytes: Long = 0L,
    val resourcesBytes: Long = 0L,
    val assetsBytes: Long = 0L,
    val otherBytes: Long = 0L,
) {
    val totalBytes: Long get() = dexBytes + nativeBytes + resourcesBytes + assetsBytes + otherBytes
}

enum class SplitCategory {
    Base,
    Abi,
    Density,
    Language,
    Feature,
}

data class SplitApkItem(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val category: SplitCategory,
)

data class AppTechnicalOverview(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val compileSdk: Int,
    val uid: Int,
    val isSystemApp: Boolean,
    val isDebuggable: Boolean,
    val enabled: Boolean,
    val abis: List<String>,
    val is32BitOnly: Boolean,
    val sourceDir: String,
    val dataDir: String,
    val totalApkBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
    val installerPackage: String?,
    val initiatingPackage: String?,
    val originatingPackage: String?,
)

data class CertificateInfo(
    val sha256: String,
    val sha1: String,
    val md5: String,
    val subject: String,
    val issuer: String,
    val serialNumber: String,
    val sigAlgName: String,
    val validFromMillis: Long,
    val validUntilMillis: Long,
    val isDebugCert: Boolean,
    val hasSigningLineage: Boolean,
    val isPlayStoreInstalled: Boolean,
    val communityVote: String?,
)

enum class ComponentType {
    Activity,
    Service,
    Receiver,
    Provider,
}

data class LibraryTag(
    val name: String,
    val category: String,
    val description: String = "",
    val website: String? = null,
    val isTrackerOrAd: Boolean = false,
)

data class NativeLibDetail(
    val name: String,
    val abi: String,
    val sizeBytes: Long,
    val elfAlignBytes: Long?,
    val zipAligned16Kb: Boolean = true,
    val tag: LibraryTag? = null,
)

data class LibraryVersionInfo(
    val name: String,
    val version: String,
)

data class ApkBuildMetadata(
    val agpVersion: String? = null,
    val signingSchemes: List<String> = emptyList(),
    val libraryVersions: List<LibraryVersionInfo> = emptyList(),
)

data class AppComponentItem(
    val className: String,
    val shortName: String,
    val label: String,
    val packageName: String,
    val type: ComponentType,
    val exported: Boolean,
    val enabled: Boolean,
    val permission: String?,
    val isBootReceiver: Boolean = false,
    val libraryTag: LibraryTag? = null,
)

data class DeepLinkInfo(
    val activityName: String,
    val uriPattern: String,
    val scheme: String,
    val host: String?,
    val path: String?,
)

data class ManifestSecurityFlags(
    val isDebuggable: Boolean,
    val allowBackup: Boolean,
    val usesCleartextTraffic: Boolean,
    val isTestOnly: Boolean,
    val hasNetworkSecurityConfig: Boolean,
    val extractNativeLibs: Boolean,
)

enum class PageAlignmentStatus {
    Compatible,
    Incompatible,
    ArchIndependent,
    Bit32Only,
    Unknown,
}

data class UnalignedLibInfo(
    val name: String,
    val abi: String,
    val alignBytes: Long?,
    val zipAligned16Kb: Boolean = true,
)

data class PageAlignmentResult(
    val status: PageAlignmentStatus,
    val checked64BitLibCount: Int = 0,
    val unalignedLibs: List<UnalignedLibInfo> = emptyList(),
)

enum class TechCategory {
    Framework,
    Language,
    Library,
    Native,
}

data class DetectedTech(
    val name: String,
    val category: TechCategory,
)

data class AppSecurityAnalysis(
    val apkSha256: String,
    val apkMd5: String,
    val dexCount: Int,
    val nativeLibCount: Int,
    val trackers: List<app.pwhs.universalinstaller.domain.model.TrackerInfo>,
    val detectedTech: List<DetectedTech>,
    val pageAlignment: PageAlignmentResult,
    val nativeLibs: List<NativeLibDetail> = emptyList(),
    val buildMetadata: ApkBuildMetadata = ApkBuildMetadata(),
    val sizeBreakdown: ApkSizeBreakdown? = null,
)

data class BulkToggleProgress(
    val enabling: Boolean,
    val completed: Int,
    val total: Int,
)

data class AppInspectorUiState(
    val isLoading: Boolean = true,
    val loadProgress: Float = 0.12f,
    val loadStageRes: Int = 0,
    val error: String? = null,
    val isExternalApk: Boolean = false,
    val apkIconBitmap: android.graphics.Bitmap? = null,
    val overview: AppTechnicalOverview? = null,
    val splits: List<SplitApkItem> = emptyList(),
    val certificates: List<CertificateInfo> = emptyList(),
    val components: List<AppComponentItem> = emptyList(),
    val deepLinks: List<DeepLinkInfo> = emptyList(),
    val manifestFlags: ManifestSecurityFlags? = null,
    val isSecurityLoading: Boolean = false,
    val securityAnalysis: AppSecurityAnalysis? = null,
    val manifestXml: String? = null,
    val isManifestLoading: Boolean = false,
    val manifestError: String? = null,
    val privilegedReady: Boolean = false,
    val isBackingUp: Boolean = false,
    val bulkToggleState: BulkToggleProgress? = null,
    val vtResult: app.pwhs.core.domain.model.VtResult? = null,
    val vtSha256: String = "",
    val showVtSheet: Boolean = false,
    val vtDisabled: Boolean = false,
    val activeScannerId: app.pwhs.core.domain.scanner.ScannerProviderId = app.pwhs.core.domain.scanner.ScannerProviderId.VIRUSDETEC,
    val actionMessage: String? = null,
)
