package app.pwhs.universalinstaller.presentation.install.controller

import android.content.Context
import app.pwhs.universalinstaller.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.solrudev.ackpine.resources.ResolvableString

/**
 * Watchdog helper for install sessions that stay committed (~90%) without a terminal callback
 * from Android's PackageManager (for example, when Google Play Protect crashes or stalls its
 * verification dialog).
 */
internal object InstallStallWatchdog {

    const val DEFAULT_COMMIT_STALL_TIMEOUT_MS = 35_000L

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
}
