package app.pwhs.updater.domain.radar

data class SideloadedAppInfo(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val signingCertSha256: String,
)

data class CommunityRadarAppUpdate(
    val packageName: String,
    val appName: String,
    val currentVersionName: String,
    val currentVersionCode: Long,
    val latestVersionName: String,
    val latestVersionCode: Long,
    val certMatchesInstalled: Boolean,
    val verifiedOfficial: Boolean,
    val hasUnofficialNewerMod: Boolean,
    val seenDevicesCount: Int,
    val updatedAt: String = "",
) {
    val hasNewerRelease: Boolean
        get() = latestVersionCode > currentVersionCode

    val isVerifiedCommunityUpdate: Boolean
        get() = latestVersionCode > currentVersionCode && verifiedOfficial
}

data class RadarScanSummary(
    val updates: List<CommunityRadarAppUpdate> = emptyList(),
    val checkedCount: Int = 0,
    val totalSideloadedCount: Int = 0,
    val hasProOrTrialAccess: Boolean = false,
    val maxAllowedForTier: Int = CommunityRadarLimits.FREE_MAX_APPS,
)

object CommunityRadarLimits {
    const val FREE_MAX_APPS = 5
    const val PRO_MAX_APPS = 200
}
