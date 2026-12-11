package app.pwhs.universalinstaller.presentation.manage.inspector

enum class InspectorTab(val index: Int) {
    Overview(0),
    Signature(1),
    Components(2),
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
)

data class DeepLinkInfo(
    val activityName: String,
    val uriPattern: String,
    val scheme: String,
    val host: String?,
    val path: String?,
)

data class AppInspectorUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val overview: AppTechnicalOverview? = null,
    val splits: List<SplitApkItem> = emptyList(),
    val certificates: List<CertificateInfo> = emptyList(),
    val components: List<AppComponentItem> = emptyList(),
    val deepLinks: List<DeepLinkInfo> = emptyList(),
    val privilegedReady: Boolean = false,
    val actionMessage: String? = null,
)
