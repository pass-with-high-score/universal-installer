package app.pwhs.core.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class SeverityLevel {
    CRITICAL,
    HIGH,
    MEDIUM,
    LOW,
    INFO;

    companion object {
        fun fromString(value: String?): SeverityLevel = when (value?.uppercase()) {
            "CRITICAL" -> CRITICAL
            "HIGH" -> HIGH
            "MEDIUM" -> MEDIUM
            "LOW" -> LOW
            else -> INFO
        }
    }
}

enum class Verdict {
    SAFE,
    RISKWARE,
    SUSPICIOUS,
    MALICIOUS;

    companion object {
        fun fromString(value: String?): Verdict = when (value?.uppercase()) {
            "MALICIOUS" -> MALICIOUS
            "SUSPICIOUS" -> SUSPICIOUS
            "RISKWARE" -> RISKWARE
            else -> SAFE
        }
    }
}

data class Finding(
    val scanner: String,
    val ruleId: String,
    val severity: SeverityLevel,
    val scoreImpact: Int = 0,
    val title: String,
    val description: String,
    val evidence: String? = null,
)

enum class SignatureStatus {
    VERIFIED_OFFICIAL,
    MODIFIED_UNOFFICIAL,
    CRITICAL_IMPERSONATION,
    UNKNOWN;

    companion object {
        fun fromString(value: String?): SignatureStatus = when (value?.trim()?.uppercase()) {
            "VERIFIED_OFFICIAL" -> VERIFIED_OFFICIAL
            "MODIFIED_UNOFFICIAL" -> MODIFIED_UNOFFICIAL
            "CRITICAL_IMPERSONATION" -> CRITICAL_IMPERSONATION
            else -> UNKNOWN
        }
    }
}

data class SignatureIntel(
    val status: SignatureStatus = SignatureStatus.UNKNOWN,
    val developerLabel: String = "",
    val isCriticalProtected: Boolean = false,
    val officialCertPrefixes: List<String> = emptyList(),
)

data class CommunityFlags(
    val hiddenAds: Int = 0,
    val fakeMod: Int = 0,
    val crash: Int = 0,
    val malware: Int = 0,
)

data class CommunityTrustProDetails(
    val installFailCount: Int = 0,
    val safeVotes: Int = 0,
    val flags: CommunityFlags = CommunityFlags(),
)

data class CommunityTrust(
    val trustScore: Int = 50,
    val verdictBadge: String = "",
    val installSuccessCount: Int = 0,
    val totalFlagsCount: Int = 0,
    val proDetails: CommunityTrustProDetails? = null,
)

data class CertContributionItem(
    val packageName: String,
    val certSha256: String,
    val versionCode: Long,
    val installerPackage: String = "com.android.vending",
)

data class ScanHistoryItem(
    val sha256: String,
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val verdict: Verdict,
    val riskScore: Int,
    val signatureStatus: SignatureStatus,
    val deviceLabel: String = "",
    val scannedAt: String = "",
)

data class ScanHistoryPage(
    val items: List<ScanHistoryItem>,
    val nextCursor: String? = null,
)

data class ScanReport(
    val sha256: String,
    val dexHashes: List<String> = emptyList(),
    val packageName: String = "",
    val appName: String = "",
    val versionName: String = "",
    val versionCode: Long = 0,
    val certSha256: String = "",
    val verdict: Verdict = Verdict.SAFE,
    val riskScore: Int = 0,
    val findings: List<Finding> = emptyList(),
    val scannerVersion: String = "1.2.1",
    val createdAt: String = "",
    val updatedAt: String = "",
    val shareUrl: String? = null,
    val signatureIntel: SignatureIntel? = null,
    val communityTrust: CommunityTrust? = null,
)

data class LookupRequest(
    val sha256: String,
    val md5: String = "",
    val packageName: String = "",
    val appName: String = "",
    val versionName: String = "",
    val versionCode: Long = 0,
    val minSdk: Int = 0,
    val targetSdk: Int = 0,
    val certSha256: String = "",
    val permissions: List<String> = emptyList(),
    val services: List<String> = emptyList(),
    val receivers: List<String> = emptyList(),
    val installerPackage: String = "",
)

data class LookupResponse(
    val cached: Boolean = false,
    val needUpload: Boolean = false,
    val report: ScanReport? = null,
    val precheckReport: ScanReport? = null,
    val shareUrl: String? = null,
    val signatureIntel: SignatureIntel? = null,
    val communityTrust: CommunityTrust? = null,
)

data class UploadTicketResponse(
    val jobId: String,
    val uploadUrl: String,
    val method: String = "PUT",
    val contentType: String = "application/vnd.android.package-archive",
    val expiresInSeconds: Int = 900,
)

data class ScanStepUpdate(
    val jobId: String,
    val status: String,
    val stepCode: String = "",
    val progressPercent: Int = 0,
    val message: String = "",
    val errorCode: String? = null,
    val report: ScanReport? = null,
)

fun ScanReport.toVtResult(): VtResult {
    val status = when (verdict) {
        Verdict.SAFE -> VtStatus.CLEAN
        Verdict.MALICIOUS -> VtStatus.MALICIOUS
        Verdict.SUSPICIOUS,
        Verdict.RISKWARE -> VtStatus.SUSPICIOUS
    }

    val criticalOrHigh = findings.count { it.severity == SeverityLevel.CRITICAL || it.severity == SeverityLevel.HIGH }
    val medium = findings.count { it.severity == SeverityLevel.MEDIUM }
    val nonHigh = (findings.size - criticalOrHigh).coerceAtLeast(0)
    val effectiveSuspicious = when {
        medium > 0 -> medium
        status == VtStatus.SUSPICIOUS -> nonHigh.coerceAtLeast(1)
        else -> 0
    }
    val effectiveMalicious = when {
        criticalOrHigh > 0 -> criticalOrHigh
        status == VtStatus.MALICIOUS -> findings.size.coerceAtLeast(1)
        else -> 0
    }

    val engineResults = findings.map { finding ->
        VtEngineResult(
            engineName = finding.title,
            category = when (finding.severity) {
                SeverityLevel.CRITICAL, SeverityLevel.HIGH -> "malicious"
                SeverityLevel.MEDIUM -> "suspicious"
                else -> "harmless"
            },
            result = finding.description,
        )
    }

    return VtResult(
        malicious = effectiveMalicious,
        suspicious = effectiveSuspicious,
        harmless = if (findings.isEmpty()) 70 else (70 - findings.size).coerceAtLeast(0),
        undetected = 0,
        status = status,
        errorMessage = "",
        uploadProgress = 100,
        analysisId = sha256,
        engineResults = engineResults,
        report = this,
        shareUrl = shareUrl,
        signatureIntel = signatureIntel,
        communityTrust = communityTrust,
    )
}

@Serializable
data class FalsePositiveRequest(
    val sha256: String,
    val md5: String = "",
    @SerialName("package_name") val packageName: String = "",
    @SerialName("app_name") val appName: String = "",
    val reason: String,
    @SerialName("contact_email") val contactEmail: String = "",
    val category: String = "",
    @SerialName("source_url") val sourceUrl: String = "",
    @SerialName("install_source") val installSource: String = "",
    @SerialName("cert_sha256") val certSha256: String = "",
    @SerialName("cert_sha1") val certSha1: String = "",
    @SerialName("cert_subject") val certSubject: String = "",
    @SerialName("version_name") val versionName: String = "",
    @SerialName("version_code") val versionCode: Long = 0L,
    @SerialName("file_size") val fileSize: Long = 0L,
    val verdict: String = "",
    @SerialName("risk_score") val riskScore: Int? = null,
    @SerialName("triggered_rules") val triggeredRules: List<String> = emptyList(),
)

@Serializable
data class FalsePositiveSampleUpload(
    val url: String = "",
    val method: String = "PUT",
    @SerialName("content_type") val contentType: String = "application/vnd.android.package-archive",
    @SerialName("expires_in_seconds") val expiresInSeconds: Int = 900,
    @SerialName("max_bytes") val maxBytes: Long = 0L,
    @SerialName("confirm_url") val confirmUrl: String = "",
)

@Serializable
data class FalsePositiveResponse(
    val status: String = "",
    val message: String = "",
    @SerialName("report_id") val reportId: String = "",
    val sha256: String = "",
    @SerialName("need_sample_upload") val needSampleUpload: Boolean = false,
    @SerialName("sample_upload") val sampleUpload: FalsePositiveSampleUpload? = null,
)

@Serializable
data class ProStatusResponse(
    @SerialName("is_pro") val isPro: Boolean = false,
    @SerialName("pro_type") val proType: String = "free",
    @SerialName("pro_slot_required") val proSlotRequired: Boolean = false,
    @SerialName("bound_email") val boundEmail: String = "",
)
