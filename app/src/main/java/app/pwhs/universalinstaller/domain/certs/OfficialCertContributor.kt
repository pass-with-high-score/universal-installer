package app.pwhs.universalinstaller.domain.certs

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.datastore.preferences.core.edit
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.domain.model.CertContributionItem
import app.pwhs.core.network.CommunityTrustService
import app.pwhs.core.network.VirusDetecService
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext
import timber.log.Timber
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Privacy-preserving background contributor that periodically submits anonymous
 * `(packageName, certSha256, versionCode)` tuples exclusively for non-system apps
 * installed from the official Google Play Store (`com.android.vending`).
 */
object OfficialCertContributor {

    const val PLAY_STORE_INSTALLER = "com.android.vending"
    const val MAX_BATCH_ENTRIES = 100
    const val THROTTLE_INTERVAL_MS = 7L * 24 * 60 * 60 * 1000L // 7 days

    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isRunning = AtomicBoolean(false)

    /**
     * Non-blocking fire-and-forget entry point safe to call from [app.pwhs.universalinstaller.presentation.splash.SplashActivity].
     */
    fun contributeIfEligible(context: Context) {
        val appContext = context.applicationContext
        if (!isRunning.compareAndSet(false, true)) return

        backgroundScope.launch {
            try {
                runContribution(appContext)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Timber.d(t, "OfficialCertContributor finished silently")
            } finally {
                isRunning.set(false)
            }
        }
    }

    private suspend fun runContribution(appContext: Context) {
        val prefs = appContext.dataStore.data.first()
        if (SharedPrefsKeys.isSecurityScanningDisabled(prefs)) {
            return
        }

        val now = System.currentTimeMillis()
        val lastContributedAt = prefs[SharedPrefsKeys.LAST_CERT_CONTRIBUTE_AT] ?: 0L
        if (!shouldContributeNow(lastContributedAt, now)) {
            return
        }

        val entries = collectOfficialPlayStoreCerts(
            pm = appContext.packageManager,
            maxEntries = MAX_BATCH_ENTRIES,
        )
        if (entries.isEmpty()) {
            return
        }

        val httpClient = GlobalContext.getOrNull()?.getOrNull<HttpClient>()
            ?: VirusDetecService.defaultClient
        val service = CommunityTrustService(
            context = appContext,
            client = httpClient,
        )

        service.contributeCerts(entries)
            .onSuccess {
                appContext.dataStore.edit { mutablePrefs ->
                    mutablePrefs[SharedPrefsKeys.LAST_CERT_CONTRIBUTE_AT] = now
                }
            }
            .onFailure { err ->
                // Backend may be offline or returning 404 prior to rollout; swallow silently.
                Timber.d("OfficialCertContributor network call skipped: ${err.message}")
            }
    }

    internal fun shouldContributeNow(
        lastContributedAtMillis: Long,
        nowMillis: Long,
    ): Boolean {
        if (lastContributedAtMillis <= 0L) return true
        return (nowMillis - lastContributedAtMillis) >= THROTTLE_INTERVAL_MS
    }

    internal fun collectOfficialPlayStoreCerts(
        pm: PackageManager,
        maxEntries: Int = MAX_BATCH_ENTRIES,
    ): List<CertContributionItem> {
        if (maxEntries <= 0) return emptyList()
        val installedPackages = queryInstalledPackages(pm)
        if (installedPackages.isEmpty()) return emptyList()

        val result = ArrayList<CertContributionItem>(minOf(installedPackages.size, maxEntries))
        for (pkg in installedPackages) {
            if (result.size >= maxEntries) break
            val pkgName = pkg.packageName?.trim().orEmpty()
            if (pkgName.isEmpty()) continue

            val appInfo = pkg.applicationInfo ?: continue
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            if (isSystem) continue

            val installer = getInstallingPackageName(pm, pkgName)
            if (installer != PLAY_STORE_INSTALLER) continue

            val certSha256 = extractSigningCertSha256(pkg)
            if (certSha256.isEmpty()) continue

            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkg.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkg.versionCode.toLong()
            }

            result.add(
                CertContributionItem(
                    packageName = pkgName,
                    certSha256 = certSha256,
                    versionCode = versionCode,
                    installerPackage = PLAY_STORE_INSTALLER,
                ),
            )
        }
        return result
    }

    private fun queryInstalledPackages(pm: PackageManager): List<PackageInfo> {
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
            val rawCert = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = pkg.signingInfo
                val signer = signingInfo?.apkContentsSigners?.firstOrNull()
                    ?: signingInfo?.signingCertificateHistory?.firstOrNull()
                signer?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                pkg.signatures?.firstOrNull()?.toByteArray()
            } ?: return ""
            sha256Hex(rawCert)
        }.getOrDefault("")
    }

    internal fun sha256Hex(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}
