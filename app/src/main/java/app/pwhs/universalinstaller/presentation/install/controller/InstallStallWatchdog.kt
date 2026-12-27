package app.pwhs.universalinstaller.presentation.install.controller

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.solrudev.ackpine.resources.ResolvableString
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Watchdog helper for install sessions that stay committed (~90%) without a terminal callback
 * from Android's PackageManager (for example, when Google Play Protect crashes or stalls its
 * verification dialog).
 */
internal object InstallStallWatchdog {

    const val DEFAULT_COMMIT_STALL_TIMEOUT_MS = 35_000L
    private const val DEFAULT_POLL_INTERVAL_MS = 3_000L
    private const val DEFAULT_MAX_POLL_COUNT = 100

    data class PackageSnapshot(
        val installed: Boolean,
        val lastUpdateTime: Long,
        val versionCode: Long,
    )

    private val preInstallSnapshots = ConcurrentHashMap<UUID, Pair<PackageSnapshot?, Long>>()
    private val finalizedSessions = Collections.newSetFromMap(ConcurrentHashMap<UUID, Boolean>())

    fun recordPreInstallSnapshot(context: Context, sessionId: UUID, packageName: String) {
        finalizedSessions.remove(sessionId)
        val snap = capturePackageSnapshot(context, packageName)
        preInstallSnapshots[sessionId] = snap to System.currentTimeMillis()
    }

    fun tryFinalize(sessionId: UUID): Boolean = finalizedSessions.add(sessionId)

    fun clearSession(sessionId: UUID) {
        preInstallSnapshots.remove(sessionId)
        finalizedSessions.remove(sessionId)
    }

    fun isSessionInstalledSinceStart(context: Context, sessionId: UUID, packageName: String): Boolean {
        val pair = preInstallSnapshots[sessionId] ?: return false
        return isPackageInstalledSince(pair.first, capturePackageSnapshot(context, packageName), pair.second)
    }

    @Suppress("DEPRECATION")
    fun capturePackageSnapshot(context: Context, packageName: String): PackageSnapshot? {
        if (packageName.isBlank()) return null
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                pm.getPackageInfo(packageName, 0)
            }
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                pkgInfo.versionCode.toLong()
            }
            PackageSnapshot(
                installed = true,
                lastUpdateTime = pkgInfo.lastUpdateTime,
                versionCode = versionCode,
            )
        } catch (_: PackageManager.NameNotFoundException) {
            PackageSnapshot(installed = false, lastUpdateTime = 0L, versionCode = 0L)
        } catch (_: Exception) {
            null
        }
    }

    fun isPackageInstalledSince(
        before: PackageSnapshot?,
        after: PackageSnapshot?,
        installStartedAtMs: Long,
    ): Boolean {
        if (before == null || after == null || !after.installed) return false
        if (!before.installed) return true
        if (after.lastUpdateTime > before.lastUpdateTime) return true
        return after.lastUpdateTime > 0L && after.lastUpdateTime >= installStartedAtMs
    }

    fun isPrivilegedMethod(telemetryMethod: String): Boolean =
        telemetryMethod.equals("shizuku", ignoreCase = true) ||
            telemetryMethod.equals("root", ignoreCase = true)

    fun shouldSuggestDisableVerification(
        telemetryMethod: String,
        isDisableVerificationEnabled: Boolean,
    ): Boolean = isPrivilegedMethod(telemetryMethod) && !isDisableVerificationEnabled

    fun buildStalledWarning(
        context: Context,
        telemetryMethod: String,
        isDisableVerificationEnabled: Boolean,
    ): ResolvableString {
        val title = context.getString(R.string.session_stalled_title)
        val guidanceRes = when {
            shouldSuggestDisableVerification(telemetryMethod, isDisableVerificationEnabled) ->
                R.string.session_stalled_guidance_privileged
            isPrivilegedMethod(telemetryMethod) ->
                R.string.session_stalled_guidance_privileged_disabled
            else ->
                R.string.session_stalled_guidance_default
        }
        return ResolvableString.raw("$title\n${context.getString(guidanceRes)}")
    }

    fun launchWatchdog(
        scope: CoroutineScope,
        timeoutMs: Long = DEFAULT_COMMIT_STALL_TIMEOUT_MS,
        onStalled: suspend () -> Unit,
    ): Job = scope.launch {
        delay(timeoutMs)
        onStalled()
    }

    fun launchWatchdogWithPackageVerify(
        scope: CoroutineScope,
        timeoutMs: Long = DEFAULT_COMMIT_STALL_TIMEOUT_MS,
        pollIntervalMs: Long = DEFAULT_POLL_INTERVAL_MS,
        maxPollCount: Int = DEFAULT_MAX_POLL_COUNT,
        isInstalledNow: () -> Boolean,
        onAlreadyInstalled: suspend () -> Unit,
        onStalled: suspend () -> Unit,
    ): Job = scope.launch {
        delay(timeoutMs)
        if (isInstalledNow()) {
            onAlreadyInstalled()
            return@launch
        }
        onStalled()
        repeat(maxPollCount) {
            delay(pollIntervalMs)
            if (isInstalledNow()) {
                onAlreadyInstalled()
                return@launch
            }
        }
    }
}
