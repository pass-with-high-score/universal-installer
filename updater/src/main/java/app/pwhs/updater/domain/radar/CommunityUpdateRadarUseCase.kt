package app.pwhs.updater.domain.radar

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.datastore.preferences.core.Preferences
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.network.VirusTotalQuotaStore
import app.pwhs.core.network.intel.DoctorRadarService
import app.pwhs.core.network.intel.RadarCheckItem
import app.pwhs.core.network.intel.RadarUpdateItem
import app.pwhs.updater.data.local.TrackedAppDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.security.MessageDigest

class CommunityUpdateRadarUseCase(
    private val context: Context,
    private val trackedAppDao: TrackedAppDao,
    private val radarService: DoctorRadarService = DoctorRadarService(context),
) {

    suspend fun isBackgroundRadarEligible(): Boolean {
        return try {
            val prefs = context.dataStore.data.firstOrNull() ?: return false
            hasProOrTrialAccess(prefs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    suspend fun inspectLocalState(): RadarScanSummary = withContext(Dispatchers.IO) {
        val prefs = runCatching { context.dataStore.data.firstOrNull() }.getOrNull()
        val hasPro = prefs?.let { hasProOrTrialAccess(it) } ?: false
        val maxAllowed = resolveTierMaxApps(hasPro)
        val sideloaded = loadEligibleSideloadedApps()
        RadarScanSummary(
            updates = emptyList(),
            checkedCount = 0,
            totalSideloadedCount = sideloaded.size,
            hasProOrTrialAccess = hasPro,
            maxAllowedForTier = maxAllowed,
        )
    }

    suspend fun scanSideloadedApps(): RadarScanSummary = withContext(Dispatchers.IO) {
        val prefs = runCatching { context.dataStore.data.firstOrNull() }.getOrNull()
        val hasPro = prefs?.let { hasProOrTrialAccess(it) } ?: false
        val maxAllowed = resolveTierMaxApps(hasPro)
        val allSideloaded = loadEligibleSideloadedApps()
        if (allSideloaded.isEmpty()) {
            return@withContext RadarScanSummary(
                updates = emptyList(),
                checkedCount = 0,
                totalSideloadedCount = 0,
                hasProOrTrialAccess = hasPro,
                maxAllowedForTier = maxAllowed,
            )
        }

        val targetApps = allSideloaded.take(maxAllowed)
        val remoteItems = mutableListOf<RadarUpdateItem>()

        for (chunk in targetApps.chunked(NETWORK_CHUNK_SIZE)) {
            val requestItems = chunk.map { app ->
                RadarCheckItem(
                    packageName = app.packageName,
                    versionCode = app.versionCode,
                    certSha256 = app.signingCertSha256,
                )
            }
            val result = radarService.checkRadar(requestItems)
            result.fold(
                onSuccess = { items -> remoteItems.addAll(items) },
                onFailure = { err ->
                    Timber.d("Community Update Radar unavailable or failed silently: ${err.message}")
                    return@withContext RadarScanSummary(
                        updates = emptyList(),
                        checkedCount = targetApps.size,
                        totalSideloadedCount = allSideloaded.size,
                        hasProOrTrialAccess = hasPro,
                        maxAllowedForTier = maxAllowed,
                    )
                },
            )
        }

        val updates = mergeRadarResults(targetApps, remoteItems)
        RadarScanSummary(
            updates = updates,
            checkedCount = targetApps.size,
            totalSideloadedCount = allSideloaded.size,
            hasProOrTrialAccess = hasPro,
            maxAllowedForTier = maxAllowed,
        )
    }

    private suspend fun loadEligibleSideloadedApps(): List<SideloadedAppInfo> {
        val trackedPackages = runCatching {
            trackedAppDao.getAllTrackedApps().firstOrNull()?.map { it.packageName }?.toSet().orEmpty()
        }.getOrDefault(emptySet())

        val pm = context.packageManager
        val installedPackages = queryInstalledPackagesWithCerts(pm)

        return installedPackages.mapNotNull { pkg ->
            val pkgName = pkg.packageName ?: return@mapNotNull null
            if (pkgName == context.packageName || pkgName in trackedPackages) return@mapNotNull null

            val appInfo = pkg.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem) return@mapNotNull null

            val installerPkg = getInstallingPackageName(pm, pkgName)
            if (installerPkg == PLAY_STORE_INSTALLER) return@mapNotNull null

            val certSha256 = extractSigningCertSha256(pkg)
            if (certSha256.isBlank()) return@mapNotNull null

            val appName = runCatching { pm.getApplicationLabel(appInfo).toString() }
                .getOrDefault(pkgName)
                .ifBlank { pkgName }
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkg.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkg.versionCode.toLong()
            }

            SideloadedAppInfo(
                packageName = pkgName,
                appName = appName,
                versionName = pkg.versionName.orEmpty(),
                versionCode = versionCode,
                signingCertSha256 = certSha256,
            )
        }.sortedBy { it.appName.lowercase() }
    }

    private fun queryInstalledPackagesWithCerts(pm: PackageManager): List<PackageInfo> {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getInstalledPackages(PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_SIGNATURES)
            }
        }.getOrDefault(emptyList())
    }

    private fun getInstallingPackageName(pm: PackageManager, packageName: String): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
        }.getOrNull()
    }

    private fun extractSigningCertSha256(pkg: PackageInfo): String {
        return runCatching {
            val rawBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkg.signingInfo
                val signer = signingInfo?.apkContentsSigners?.firstOrNull()
                    ?: signingInfo?.signingCertificateHistory?.firstOrNull()
                signer?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkg.signatures?.firstOrNull()?.toByteArray()
            } ?: return ""
            sha256Hex(rawBytes)
        }.getOrDefault("")
    }

    companion object {
        private const val PLAY_STORE_INSTALLER = "com.android.vending"
        private const val NETWORK_CHUNK_SIZE = 100

        fun hasProOrTrialAccess(
            prefs: Preferences,
            nowMillis: Long = VirusTotalQuotaStore.currentTrueTimeMillis(),
        ): Boolean {
            if (prefs[SharedPrefsKeys.IS_PRO_USER] == true) return true
            val trialExp = prefs[SharedPrefsKeys.PRO_TRIAL_EXPIRATION_TIMESTAMP] ?: 0L
            if (trialExp > nowMillis) return true
            val syncToken = prefs[SharedPrefsKeys.SYNC_TOKEN]?.trim().orEmpty()
            if (syncToken.isNotBlank()) {
                val syncExp = prefs[SharedPrefsKeys.SYNC_TOKEN_EXPIRES_AT] ?: 0L
                if (syncExp <= 0L || nowMillis < syncExp) return true
            }
            return false
        }

        fun resolveTierMaxApps(hasProOrTrialAccess: Boolean): Int {
            return if (hasProOrTrialAccess) {
                CommunityRadarLimits.PRO_MAX_APPS
            } else {
                CommunityRadarLimits.FREE_MAX_APPS
            }
        }

        fun mergeRadarResults(
            localApps: List<SideloadedAppInfo>,
            remoteItems: List<RadarUpdateItem>,
        ): List<CommunityRadarAppUpdate> {
            val localByPkg = localApps.associateBy { it.packageName }
            return remoteItems.mapNotNull { remote ->
                val local = localByPkg[remote.packageName] ?: return@mapNotNull null
                val hasNewer = remote.latestVersionCode > local.versionCode
                if (!hasNewer && !remote.hasUnofficialNewerMod) return@mapNotNull null
                CommunityRadarAppUpdate(
                    packageName = local.packageName,
                    appName = local.appName,
                    currentVersionName = local.versionName,
                    currentVersionCode = local.versionCode,
                    latestVersionName = remote.latestVersionName,
                    latestVersionCode = remote.latestVersionCode,
                    certMatchesInstalled = remote.certMatchesInstalled,
                    verifiedOfficial = remote.verifiedOfficial,
                    hasUnofficialNewerMod = remote.hasUnofficialNewerMod,
                    seenDevicesCount = remote.seenDevicesCount,
                    updatedAt = remote.updatedAt,
                )
            }.sortedWith(
                compareByDescending<CommunityRadarAppUpdate> { it.isVerifiedCommunityUpdate }
                    .thenByDescending { it.hasNewerRelease }
                    .thenBy { it.appName.lowercase() },
            )
        }

        fun sha256Hex(bytes: ByteArray): String {
            if (bytes.isEmpty()) return ""
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
