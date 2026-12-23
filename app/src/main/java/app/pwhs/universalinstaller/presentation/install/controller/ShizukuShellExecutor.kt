package app.pwhs.universalinstaller.presentation.install.controller

import android.content.Context
import android.content.pm.PackageManager
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import timber.log.Timber

/**
 * Run privileged `pm` commands via Shizuku's `newProcess()` — same shell UID (2000) that
 * `adb shell` runs as, so per-user uninstall and disable of system apps work without Root.
 *
 * Shizuku v13 moved `newProcess` to private visibility to push callers toward the
 * UserService/AIDL pattern. A UserService would take ~100 LOC for a one-shot shell wrapper,
 * so instead we call via reflection. If a future Shizuku release ever removes the method,
 * [isReady] flips to false and the ViewModel routes users to the "Root required" dialog.
 */
object ShizukuShellExecutor {

    private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z0-9._]+$")
    private val COMPONENT_NAME_REGEX = Regex("^[A-Za-z0-9._$]+$")

    data class BatchComponentResult(
        val succeeded: Set<String>,
        val failed: Set<String>,
    )

    private val newProcessMethod: java.lang.reflect.Method? = try {
        Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java,
        ).apply { isAccessible = true }
    } catch (t: Throwable) {
        Timber.w(t, "Shizuku.newProcess not reachable — Shizuku shell path disabled")
        null
    }

    fun isReady(context: Context? = null): Boolean {
        if (newProcessMethod == null) return false
        return try {
            Shizuku.pingBinder() &&
                !Shizuku.isPreV11() &&
                app.pwhs.universalinstaller.util.ShizukuServices.hasShizukuPermission(context)
        } catch (t: Throwable) {
            Timber.w(t, "Shizuku readiness check failed")
            false
        }
    }

    /**
     * Shells out via Shizuku's remote process. Package name is regex-validated to block
     * shell injection — in practice the caller feeds a PackageManager-sourced string that
     * can't contain metacharacters, but we verify anyway.
     */
    suspend fun uninstallSystemApp(
        packageName: String,
        method: SystemAppMethod,
    ): Result<String> = withContext(Dispatchers.IO) {
        require(packageName.matches(Regex("^[A-Za-z0-9._]+$"))) {
            "Refusing to shell out with suspicious package name: $packageName"
        }
        val reflectedMethod = newProcessMethod
            ?: return@withContext Result.failure(
                IllegalStateException("Shizuku.newProcess unavailable on this Shizuku build"),
            )
        val cmd = when (method) {
            SystemAppMethod.UninstallForUser0 -> "pm uninstall --user 0 $packageName"
            SystemAppMethod.Disable -> "pm disable-user --user 0 $packageName"
        }
        runCatching {
            val process = reflectedMethod.invoke(
                null,
                arrayOf("sh", "-c", cmd),
                null,
                null,
            ) as Process
            val stdout = process.inputStream.bufferedReader().use { it.readText() }
            val stderr = process.errorStream.bufferedReader().use { it.readText() }
            val exitCode = process.waitFor()
            // Same token strategy as the Root path — `pm` on some ROMs returns 0 for soft
            // failures like `Failure [NOT_INSTALLED_FOR_USER]`, so we verify both.
            val successToken = when (method) {
                SystemAppMethod.UninstallForUser0 -> "Success"
                SystemAppMethod.Disable -> "new state: disabled"
            }
            if (exitCode != 0 || !stdout.contains(successToken, ignoreCase = true)) {
                throw RuntimeException(
                    "shizuku pm failed (exit=$exitCode): ${stdout.ifBlank { stderr }.ifBlank { "no output" }}",
                )
            }
            stdout
        }
    }

    /**
     * Generic-shell helpers for the Manage tab's per-app actions. Force-stop/enable/disable
     * don't fit `SystemAppMethod`'s narrow uninstall-vs-disable contract, but the shell-out
     * mechanics (reflection, package validation, exit-code+token verification) are the same.
     */

    suspend fun forceStop(packageName: String): Result<String> =
        runShell(packageName, "am force-stop $packageName", successToken = null)

    suspend fun setEnabled(packageName: String, enabled: Boolean): Result<String> {
        val cmd = if (enabled) "pm enable $packageName"
            else "pm disable-user --user 0 $packageName"
        val token = if (enabled) "new state: enabled" else "new state: disabled"
        return runShell(packageName, cmd, successToken = token)
    }

    /**
     * `pm clear` wipes cache + data + obb. The shell UID can run this against any package
     * on supported builds; the activity-manager service performs the actual deletion under
     * `system` uid so file permissions don't matter.
     */
    suspend fun clearAppData(packageName: String): Result<String> =
        runShell(packageName, "pm clear $packageName", successToken = "Success")

    /** Launches the app via Shizuku shell using monkey to bypass ROM restrictions. */
    suspend fun launchApp(packageName: String): Result<String> =
        runShell(packageName, "monkey -p $packageName -c android.intent.category.LAUNCHER 1", successToken = null)

    /** Sets appops mode (e.g. REQUEST_INSTALL_PACKAGES ignore) for a package via Shizuku shell. */
    suspend fun setAppOp(packageName: String, op: String, mode: String): Result<String> =
        runShell(packageName, "appops set $packageName $op $mode", successToken = null)

    /** Compiles package code via Dex2oat with speed filter. */
    suspend fun compilePackage(packageName: String): Result<String> =
        runShell(packageName, "cmd package compile -m speed -f $packageName", successToken = null, timeoutSeconds = 120)

    /** Enables or disables a single component (Activity/Service/Receiver/Provider) via Shizuku. */
    suspend fun setComponentEnabled(
        packageName: String,
        componentName: String,
        enabled: Boolean,
    ): Result<String> {
        require(componentName.matches(Regex("^[A-Za-z0-9._$]+$"))) {
            "Refusing to shell out with suspicious component name: $componentName"
        }
        val target = "$packageName/$componentName"
        if (enabled) {
            return runArgv(
                packageName = packageName,
                argv = arrayOf("pm", "enable", "--user", "0", target),
                successToken = "new state: enabled",
            )
        }
        val disableResult = runArgv(
            packageName = packageName,
            argv = arrayOf("pm", "disable", "--user", "0", target),
            successToken = "new state: disabled",
        )
        if (disableResult.isSuccess) return disableResult
        return runArgv(
            packageName = packageName,
            argv = arrayOf("pm", "disable-user", "--user", "0", target),
            successToken = "new state: disabled",
        )
    }

    internal fun buildBatchComponentScript(
        packageName: String,
        componentNames: List<String>,
        enabled: Boolean,
    ): String {
        require(packageName.matches(PACKAGE_NAME_REGEX)) {
            "Refusing to shell out with suspicious package name: $packageName"
        }
        componentNames.forEach { name ->
            require(name.matches(COMPONENT_NAME_REGEX)) {
                "Refusing to shell out with suspicious component name: $name"
            }
        }
        val quoted = componentNames.joinToString(" ") { "'$packageName/$it'" }
        return if (enabled) {
            """
            for c in $quoted; do
              out=$(pm enable --user 0 "${'$'}c" 2>&1)
              case "${'$'}out" in
                *"new state: enabled"*) printf 'OK:%s\n' "${'$'}c" ;;
                *) printf 'ERR:%s\n' "${'$'}c" ;;
              esac
            done
            """.trimIndent()
        } else {
            """
            for c in $quoted; do
              out=$(pm disable --user 0 "${'$'}c" 2>&1)
              case "${'$'}out" in
                *"new state: disabled"*) printf 'OK:%s\n' "${'$'}c" ;;
                *)
                  out2=$(pm disable-user --user 0 "${'$'}c" 2>&1)
                  case "${'$'}out2" in
                    *"new state: disabled"*) printf 'OK:%s\n' "${'$'}c" ;;
                    *) printf 'ERR:%s\n' "${'$'}c" ;;
                  esac
                  ;;
              esac
            done
            """.trimIndent()
        }
    }

    internal fun parseBatchComponentOutput(
        packageName: String,
        requested: List<String>,
        stdout: String,
    ): BatchComponentResult {
        val prefix = "$packageName/"
        val succeeded = mutableSetOf<String>()
        stdout.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.startsWith("OK:")) {
                succeeded.add(trimmed.removePrefix("OK:").removePrefix(prefix))
            }
        }
        val failed = requested.filterNot { it in succeeded }.toSet()
        return BatchComponentResult(succeeded = succeeded, failed = failed)
    }

    /** Enables or disables multiple components in a single shell invocation via Shizuku. */
    suspend fun setComponentsEnabledBatch(
        packageName: String,
        componentNames: List<String>,
        enabled: Boolean,
    ): Result<BatchComponentResult> {
        if (componentNames.isEmpty()) {
            return Result.success(BatchComponentResult(emptySet(), emptySet()))
        }
        val script = try {
            buildBatchComponentScript(packageName, componentNames, enabled)
        } catch (t: Throwable) {
            return Result.failure(t)
        }
        val timeoutSeconds = maxOf(30L, componentNames.size * 2L)
        return runShell(
            packageName = packageName,
            cmd = script,
            successToken = null,
            timeoutSeconds = timeoutSeconds,
        ).map { stdout -> parseBatchComponentOutput(packageName, componentNames, stdout) }
    }

    /** Starts an activity directly via `am start -n` (supports non-exported activities & `$` inner classes). */
    suspend fun startActivity(packageName: String, activityName: String): Result<String> {
        require(activityName.matches(Regex("^[A-Za-z0-9._$]+$"))) {
            "Refusing to shell out with suspicious activity name: $activityName"
        }
        return runArgv(
            packageName = packageName,
            argv = arrayOf("am", "start", "-n", "$packageName/$activityName"),
            successToken = null,
        )
    }

    /** Restores a system app uninstalled for user 0 via `pm install-existing`. */
    suspend fun installExisting(packageName: String): Result<String> =
        runShell(packageName, "pm install-existing --user 0 $packageName", successToken = "installed for user")

    /**
     * Uninstalls package via Shizuku shell with optional privileged flags.
     */
    suspend fun uninstallPackage(
        packageName: String,
        keepData: Boolean,
        allUsers: Boolean,
    ): Result<String> {
        val cmd = buildString {
            append("pm uninstall ")
            if (keepData) append("-k ")
            if (!allUsers) append("--user 0 ")
            append(packageName)
        }
        return runShell(packageName, cmd, successToken = "Success")
    }

    /**
     * Single-shot shell. [successToken] gates "did the command actually do the thing" beyond
     * the exit code — `pm` is notorious for printing soft failures ("Failure [...]") with
     * exit 0. Pass `null` for commands like `am force-stop` that have no output on success.
     *
     * [timeoutSeconds] guards against vendor-specific hangs (e.g. `pm clear --cache-only`
     * never returns on Xiaomi HyperOS Android 15). Without this the calling coroutine sits
     * forever in process.waitFor() and the user gets no feedback.
     */
    private suspend fun runShell(
        packageName: String,
        cmd: String,
        successToken: String?,
        timeoutSeconds: Long = 15,
    ): Result<String> = runArgv(
        packageName = packageName,
        argv = arrayOf("sh", "-c", cmd),
        successToken = successToken,
        timeoutSeconds = timeoutSeconds,
    )

    private suspend fun runArgv(
        packageName: String,
        argv: Array<String>,
        successToken: String?,
        timeoutSeconds: Long = 15,
    ): Result<String> = withContext(Dispatchers.IO) {
        require(packageName.matches(Regex("^[A-Za-z0-9._]+$"))) {
            "Refusing to shell out with suspicious package name: $packageName"
        }
        val reflected = newProcessMethod
            ?: return@withContext Result.failure(
                IllegalStateException("Shizuku.newProcess unavailable on this Shizuku build"),
            )
        runCatching {
            val process = reflected.invoke(
                null,
                argv,
                null,
                null,
            ) as Process
            val timedOut = AtomicBoolean(false)
            val (stdout, stderr, exitCode) = coroutineScope {
                val watchdog = launch {
                    delay(timeoutSeconds * 1000L)
                    timedOut.set(true)
                    runCatching { process.destroyForcibly() }
                    runCatching { process.destroy() }
                }
                try {
                    val outDeferred = async(Dispatchers.IO) {
                        runCatching { process.inputStream.bufferedReader().use { it.readText() } }
                            .getOrDefault("")
                    }
                    val errDeferred = async(Dispatchers.IO) {
                        runCatching { process.errorStream.bufferedReader().use { it.readText() } }
                            .getOrDefault("")
                    }
                    val code = withContext(Dispatchers.IO) { process.waitFor() }
                    Triple(outDeferred.await(), errDeferred.await(), code)
                } finally {
                    watchdog.cancel()
                }
            }
            if (timedOut.get()) {
                val cmdLabel = argv.joinToString(" ")
                throw RuntimeException(
                    "shizuku shell timed out after ${timeoutSeconds}s — vendor build may have a broken `$cmdLabel` (try Force stop first, or use Clear all data)",
                )
            }
            val tokenOk = successToken == null || stdout.contains(successToken, ignoreCase = true)
            if (exitCode != 0 || !tokenOk) {
                val rawOutput = stdout.ifBlank { stderr }.ifBlank { "no output" }
                val summary = if (rawOutput.contains("\n\tat ")) {
                    rawOutput.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: rawOutput.trim()
                } else {
                    rawOutput.trim()
                }
                throw RuntimeException(
                    "shizuku shell failed (exit=$exitCode): $summary",
                )
            }
            stdout
        }
    }
}
