package app.pwhs.universalinstaller.presentation.install.controller

import android.app.Application
import android.content.pm.PackageManager
import androidx.datastore.preferences.core.edit
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.telemetry.Telemetry
import app.pwhs.universalinstaller.telemetry.TelemetryEvents
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import rikka.shizuku.Shizuku
import timber.log.Timber

/**
 * One-shot probe at process start: if the user has USE_ROOT or USE_SHIZUKU on but the
 * underlying backend isn't actually usable (root revoked, Shizuku app stopped or
 * permission revoked), flip the pref OFF so the rest of the app — InstallerModeBadge,
 * settings UI, install routing — falls back to the standard system installer instead of
 * surfacing low-level binder/shell errors.
 *
 * The per-install fallback in [InstallViewModel.activeController] still handles the
 * race where the backend dies between this probe and a later install; this just keeps
 * the persisted prefs honest across cold starts.
 */
object BackendSelfHeal {

    private const val REPORT_COOLDOWN_MS = 24L * 60L * 60L * 1000L

    @Volatile
    private var done: Boolean = false

    suspend fun runOnce(application: Application, factory: InstallerBackendFactory) {
        if (done) return
        done = true

        val prefs = try {
            application.dataStore.data.first()
        } catch (t: Throwable) {
            Timber.w(t, "BackendSelfHeal: failed to read prefs")
            return
        }

        val probes = mutableListOf<Pair<String, Boolean>>()

        val useRoot = prefs[PreferencesKeys.USE_ROOT] ?: false
        if (useRoot) {
            val state = try {
                factory.probeRootState()
            } catch (t: Throwable) {
                Timber.w(t, "BackendSelfHeal: root probe threw")
                RootState.UNAVAILABLE
            }
            val healthy = state != RootState.UNAVAILABLE &&
                state != RootState.NOT_ROOTED &&
                state != RootState.DENIED
            probes += "root" to healthy
            if (!healthy) {
                Timber.i("BackendSelfHeal: USE_ROOT on but root not currently ready ($state) — keeping pref, runtime will fall back if needed")
            }
        }

        val useShizuku = prefs[PreferencesKeys.USE_SHIZUKU] ?: false
        if (useShizuku) {
            val healthy = awaitShizukuReady(application)
            probes += "shizuku" to healthy
            if (!healthy) {
                Timber.i("BackendSelfHeal: USE_SHIZUKU on but Shizuku not ready within probe window — keeping pref, runtime will fall back if needed")
            }
        }

        if (probes.isEmpty()) return

        val signature = probes.joinToString(",") { (method, healthy) -> "$method:$healthy" }
        val now = System.currentTimeMillis()
        val lastReportedAt = prefs[PreferencesKeys.BACKEND_HEALTH_LAST_REPORTED_AT] ?: 0L
        val lastSignature = prefs[PreferencesKeys.BACKEND_HEALTH_LAST_SIGNATURE]
        if (signature == lastSignature && now - lastReportedAt < REPORT_COOLDOWN_MS) {
            return
        }

        probes.forEach { (method, healthy) -> reportHealth(method, healthy) }
        runCatching {
            application.dataStore.edit {
                it[PreferencesKeys.BACKEND_HEALTH_LAST_REPORTED_AT] = now
                it[PreferencesKeys.BACKEND_HEALTH_LAST_SIGNATURE] = signature
            }
        }.onFailure { Timber.w(it, "BackendSelfHeal: failed to persist report timestamp") }
    }

    /**
     * Only backends the user actually turned on are reported, so the denominator is "people who
     * chose this backend" — the population whose setup we can hope to fix. Cold starts where
     * nothing privileged is enabled say nothing and send nothing.
     */
    private fun reportHealth(method: String, healthy: Boolean) {
        Telemetry.event(
            TelemetryEvents.BACKEND_HEALTH,
            TelemetryEvents.PARAM_METHOD to method,
            TelemetryEvents.PARAM_HEALTHY to healthy,
        )
    }

    // Shizuku's binder is bound asynchronously after the app starts, so an immediate
    // pingBinder() right at process launch can return false even when Shizuku is healthy.
    // Poll briefly (~2s) to give the binder a chance to land before we conclude it's gone.
    private suspend fun awaitShizukuReady(context: android.content.Context, timeoutMs: Long = 2000L, stepMs: Long = 100L): Boolean {
        var elapsed = 0L
        while (elapsed <= timeoutMs) {
            if (probeShizukuReady(context)) return true
            delay(stepMs)
            elapsed += stepMs
        }
        return false
    }

    private fun probeShizukuReady(context: android.content.Context): Boolean = try {
        Shizuku.pingBinder() &&
            !Shizuku.isPreV11() &&
            app.pwhs.universalinstaller.util.ShizukuServices.hasShizukuPermission(context)
    } catch (t: Throwable) {
        Timber.w(t, "BackendSelfHeal: Shizuku probe threw")
        false
    }
}
