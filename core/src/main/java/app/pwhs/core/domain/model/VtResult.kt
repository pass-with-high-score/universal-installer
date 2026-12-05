package app.pwhs.core.domain.model

enum class VtStatus {
    CLEAN,
    MALICIOUS,
    SUSPICIOUS,
    NOT_FOUND,
    NO_API_KEY,
    /** HTTP 401/403 — the key is wrong, revoked, or lacks access. Distinct from a missing key. */
    INVALID_API_KEY,
    /** HTTP 429 — free tier allows 4 requests/minute and 500/day. Retrying later works. */
    RATE_LIMITED,
    ERROR,
    TOO_LARGE,
    SCANNING,    // hashing + hash lookup
    UPLOADING,   // posting bytes to VirusTotal
    QUEUED,      // VT received the file and queued it
    ANALYZING,   // VT engines are running
}

/**
 * Per-engine scan result from VirusTotal's `last_analysis_results`.
 * @param engineName  e.g. "Kaspersky", "Avira", "ClamAV"
 * @param category    one of "malicious", "suspicious", "harmless", "undetected", "type-unsupported", "timeout", "failure"
 * @param result      detection label when positive, e.g. "Trojan.GenericKD.12345"; null/blank when clean
 */
data class VtEngineResult(
    val engineName: String,
    val category: String,
    val result: String?,
)

enum class VtScanPhase {
    NONE,
    HASHING,
    LOOKUP_CACHE,
    UPLOADING,
    QUEUED,
    ANALYZING,
    FALLBACK,
}

data class VtResult(
    val malicious: Int = 0,
    val suspicious: Int = 0,
    val harmless: Int = 0,
    val undetected: Int = 0,
    val status: VtStatus = VtStatus.NO_API_KEY,
    val errorMessage: String = "",
    val uploadProgress: Int = 0,   // 0..100, meaningful for UPLOADING / ANALYZING
    val analysisId: String = "",
    val engineResults: List<VtEngineResult> = emptyList(),
    val report: ScanReport? = null,
    /** True when the report came only from lightweight metadata precheck (no DEX/binary scan). */
    val isPrecheckOnly: Boolean = false,
    /** Granular active phase while a scan is in progress. */
    val scanPhase: VtScanPhase = VtScanPhase.NONE,
    /** Optional backend-provided description of the active analysis stage. */
    val stageDescription: String = "",
    /** Public shareable report URL returned by AppShield / VirusDetec. */
    val shareUrl: String? = null,
    /** Official developer signature verification intelligence. */
    val signatureIntel: SignatureIntel? = null,
    /** Community install & report trust score summary. */
    val communityTrust: CommunityTrust? = null,
)
