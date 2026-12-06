package app.pwhs.universalinstaller.presentation.install.controller

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.presentation.install.dialog.InstallerOverrides
import app.pwhs.universalinstaller.presentation.install.isKnoxOrSecureFolder
import app.pwhs.universalinstaller.presentation.setting.DEFAULT_INSTALLER_PACKAGE_NAME
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Root-based targeted installer. Shells out to `pm install-create --user <id>` →
 * `pm install-write` (one per APK split) → `pm install-commit`, so users on
 * Root-only setups (no Shizuku) can install into a work profile / secondary user.
 *
 * APK bytes go straight into `pm install-write` — a root-readable path, or the
 * command's stdin. Nothing is copied into this app's data/cache, and nothing is
 * staged under `/data/local/tmp`. If the length is unknown the stream is counted
 * once, then streamed. If stdin streaming fails, the install fails.
 *
 * For Samsung Knox / Secure Folder profiles, direct session streaming is blocked
 * with INSTALL_FAILED_USER_RESTRICTED (PersonaServiceHelper blocks INSTALL_FROM_ADB).
 * We handle this by installing for user 0 and cloning via `pm install-existing --user <id>`.
 */
object RootTargetedInstaller {

    private const val WRITE_TIMEOUT_SEC = 600L

    private class SplitPayload(
        val sessionName: String,
        val size: Long,
        val directPath: String?,
        val open: () -> InputStream,
    )

    /**
     * @param userId target user id, or a negative value to omit `--user` (install for the
     *   default/all-users scope — used for the normal current-user install).
     * @param packageName the app being installed, for per-app installer-source overrides.
     */
    suspend fun install(
        context: Context,
        uris: List<Uri>,
        userId: Int,
        packageName: String = "",
        allowDowngrade: Boolean = false,
        abiOverride: String? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val isKnox = isKnoxOrSecureFolder(userId)
            val createArgs = buildCreateArgs(context, packageName, allowDowngrade, abiOverride)
            val payloads = uris.mapIndexed { idx, uri -> payloadFromUri(context, uri, "split_$idx") }
            require(payloads.isNotEmpty()) { "No APK found to install" }

            val targetPkg = packageName.ifBlank {
                payloads.firstNotNullOfOrNull { payload ->
                    payload.directPath?.let { extractPackageName(context, File(it)) }
                }.orEmpty()
            }

            val knownTotal = payloads.sumOf { it.size.coerceAtLeast(0L) }
            val writeAll: (String, (Float) -> Unit) -> Unit = { sessionId, report ->
                var written = 0L
                payloads.forEachIndexed { idx, payload ->
                    writeSplit(sessionId, payload) { n ->
                        written += n
                        val fraction = if (knownTotal > 0L) {
                            (written.toFloat() / knownTotal).coerceIn(0f, 1f)
                        } else {
                            (idx + 1f) / payloads.size
                        }
                        report(fraction)
                    }
                }
            }

            if (isKnox && userId > 0 && targetPkg.isNotBlank()) {
                installForKnoxOrRestrictedUser(userId, targetPkg, createArgs, writeAll, onProgress)
            } else {
                try {
                    val sessionId = createSession(userId, createArgs)
                    onProgress(0.05f)
                    writeAll(sessionId) { fraction -> onProgress(0.05f + 0.9f * fraction) }
                    commitSession(sessionId)
                    onProgress(1f)
                } catch (e: Exception) {
                    if (userId > 0 && targetPkg.isNotBlank() &&
                        e.message?.contains("INSTALL_FAILED_USER_RESTRICTED", ignoreCase = true) == true
                    ) {
                        Timber.w("Direct session install into user $userId failed with user restriction; falling back to Knox / clone install flow")
                        installForKnoxOrRestrictedUser(userId, targetPkg, createArgs, writeAll, onProgress)
                    } else {
                        throw e
                    }
                }
            }
        }
    }

    private fun payloadFromUri(context: Context, uri: Uri, sessionName: String): SplitPayload {
        val path = if (uri.scheme == "file") uri.path else null
        return SplitPayload(
            sessionName = sessionName,
            size = querySize(context, uri),
            directPath = path,
            open = {
                context.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("Failed to open URI $uri")
            },
        )
    }

    private fun querySize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            val len = uri.path?.let { File(it).length() } ?: -1L
            return if (len > 0L) len else -1L
        }
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (!c.moveToFirst()) return@use -1L
                    val i = c.getColumnIndex(OpenableColumns.SIZE)
                    if (i >= 0 && !c.isNull(i)) c.getLong(i) else -1L
                } ?: -1L
        }.getOrDefault(-1L)
    }

    private fun extractPackageName(context: Context, file: File): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageArchiveInfo(
                    file.absolutePath,
                    android.content.pm.PackageManager.PackageInfoFlags.of(0)
                )?.packageName
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)?.packageName
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun isPackageInstalledForUser(userId: Int, packageName: String): Boolean {
        val res = Shell.cmd("pm list packages --user $userId $packageName").exec()
        return res.isSuccess && res.out.any { it.trim() == "package:$packageName" }
    }

    private fun installForKnoxOrRestrictedUser(
        targetUserId: Int,
        packageName: String,
        createArgs: List<String>,
        writeAll: (String, (Float) -> Unit) -> Unit,
        onProgress: (Float) -> Unit,
    ) {
        Timber.i("RootTargetedInstaller: Installing $packageName for restricted/Knox user $targetUserId via user 0")
        val isAlreadyOnUser0 = isPackageInstalledForUser(0, packageName)

        val session0 = createSession(userId = 0, createArgs)
        onProgress(0.05f)
        writeAll(session0) { fraction -> onProgress(0.05f + 0.75f * fraction) }
        commitSession(session0)
        onProgress(0.85f)

        val installExistingResult = Shell.cmd("pm install-existing --user $targetUserId $packageName").exec()
        val outText = installExistingResult.out.joinToString("\n")
        if (!installExistingResult.isSuccess || !outText.contains("installed for user", ignoreCase = true)) {
            if (!isAlreadyOnUser0) {
                Shell.cmd("pm uninstall --user 0 $packageName").exec()
            }
            throw RuntimeException(
                "pm install-existing --user $targetUserId failed: ${joinErr(installExistingResult)}"
            )
        }
        onProgress(0.95f)

        if (!isAlreadyOnUser0) {
            Timber.d("RootTargetedInstaller: Package $packageName was not on user 0 before; removing from user 0")
            Shell.cmd("pm uninstall --user 0 $packageName").exec()
        }
        onProgress(1f)
    }

    /**
     * Build the `pm install-create` flags from the Root install prefs so the shell path
     * honours the same options as the UI/profiles (replace, downgrade, test, grant-all,
     * bypass-low-target-sdk, installer source) instead of only `-r`.
     */
    private suspend fun buildCreateArgs(
        context: Context,
        packageName: String,
        allowDowngrade: Boolean,
        abiOverride: String?,
    ): List<String> {
        val prefs = runCatching { context.dataStore.data.first() }.getOrNull()
        val args = mutableListOf<String>()
        if (prefs?.get(PreferencesKeys.ROOT_REPLACE_EXISTING) != false) args += "-r" // default ON
        if (allowDowngrade || prefs?.get(PreferencesKeys.ROOT_REQUEST_DOWNGRADE) == true) args += "-d"
        if (prefs?.get(PreferencesKeys.ROOT_ALLOW_TEST) == true) args += "-t"
        if (prefs?.get(PreferencesKeys.ROOT_GRANT_ALL_PERMISSIONS) == true) args += "-g"
        if (prefs?.get(PreferencesKeys.ROOT_BYPASS_LOW_TARGET_SDK) == true &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) args += "--bypass-low-target-sdk-block"
        if (prefs?.get(PreferencesKeys.ROOT_DONT_KILL_APP) == true) args += "--dont-kill"
        if (prefs?.get(PreferencesKeys.ROOT_DISABLE_VERIFICATION) == true &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) args += "--skip-verification"
        if (prefs?.get(PreferencesKeys.ROOT_ENABLE_ROLLBACK) == true &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) args += "--enable-rollback"
        if (prefs?.get(PreferencesKeys.ROOT_REQUEST_UPDATE_OWNERSHIP) == true &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
        ) args += "--update-ownership"
        val sanitizedAbi = app.pwhs.universalinstaller.presentation.install.util.AbiOverrideUtil.sanitize(abiOverride)
        if (sanitizedAbi != null) args += "--abi $sanitizedAbi"
        if (prefs?.get(PreferencesKeys.ROOT_SET_INSTALL_SOURCE) == true) {
            val override = if (packageName.isNotBlank()) {
                InstallerOverrides.get(prefs[PreferencesKeys.INSTALLER_OVERRIDES], packageName)
            } else null
            val installer = override
                ?: prefs[PreferencesKeys.ROOT_INSTALLER_PACKAGE_NAME]?.trim()?.ifBlank { DEFAULT_INSTALLER_PACKAGE_NAME }
                ?: DEFAULT_INSTALLER_PACKAGE_NAME
            if (installer.isNotBlank()) args += "-i $installer"
        }
        return args
    }

    private fun createSession(userId: Int, createArgs: List<String>): String {
        val userArg = if (userId >= 0) "--user $userId " else ""
        val flags = createArgs.joinToString(" ")
        val result = Shell.cmd("pm install-create $userArg$flags".trim()).exec()
        if (!result.isSuccess) {
            throw RuntimeException("pm install-create failed: ${joinErr(result)}")
        }
        val line = result.out.joinToString("\n")
        val sessionId = extractSessionId(line)
            ?: throw RuntimeException("Could not parse session id from: $line")
        Timber.d("RootTargetedInstaller: created session=$sessionId user=$userId")
        return sessionId
    }

    private fun writeSplit(
        sessionId: String,
        split: SplitPayload,
        onBytes: (Int) -> Unit,
    ) {
        val path = split.directPath
        if (path != null && rootCanRead(path)) {
            val size = if (split.size > 0L) split.size else File(path).length()
            if (size <= 0L) throw RuntimeException("Cannot determine size of $path")
            writeByPath(sessionId, split.sessionName, size, path)
            onBytes(size.coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            return
        }

        val size = if (split.size > 0L) split.size else measure(split.open)
        streamToSession(sessionId, split.sessionName, size, split.open, onBytes)
    }

    /** Second pass over a source that did not report its length. No file is created. */
    private fun measure(open: () -> InputStream): Long {
        var total = 0L
        open().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
            }
        }
        if (total <= 0L) throw RuntimeException("APK is empty or its length is unknown")
        return total
    }

    private fun writeByPath(sessionId: String, name: String, size: Long, path: String) {
        val q = shQuote(path)
        var result = Shell.cmd("pm install-write -S $size $sessionId $name $q").exec()
        if (!pmOk(result)) {
            result = Shell.cmd("cat $q | pm install-write -S $size $sessionId $name -").exec()
        }
        if (!pmOk(result)) {
            throw RuntimeException("pm install-write failed for $name: ${joinErr(result)}")
        }
    }

    private fun streamToSession(
        sessionId: String,
        name: String,
        size: Long,
        open: () -> InputStream,
        onBytes: (Int) -> Unit,
    ) {
        val cmd = "pm install-write -S $size $sessionId $name -"
        val process = ProcessBuilder("su", "-c", cmd)
            .redirectErrorStream(true)
            .start()
        try {
            open().use { input ->
                process.outputStream.use { out -> copyCounting(input, out, onBytes) }
            }
        } catch (t: Throwable) {
            destroy(process)
            throw t
        }
        val output = finish(process, cmd)
        if (process.exitValue() != 0 || output.contains("Failure", ignoreCase = true)) {
            throw RuntimeException("pm install-write failed for $name: ${output.trim()}")
        }
    }

    private fun copyCounting(input: InputStream, out: java.io.OutputStream, onBytes: (Int) -> Unit) {
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            onBytes(n)
        }
    }

    private fun finish(process: Process, cmd: String): String {
        val finished = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.waitFor(WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
        } else {
            process.waitFor()
            true
        }
        if (!finished) {
            destroy(process)
            throw RuntimeException("Command timed out: $cmd")
        }
        return process.inputStream.bufferedReader().use { it.readText() }
    }

    private fun destroy(process: Process) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) process.destroyForcibly()
            else process.destroy()
        }
    }

    private fun rootCanRead(path: String): Boolean {
        val res = Shell.cmd("[ -r ${shQuote(path)} ] && echo yes").exec()
        return res.isSuccess && res.out.joinToString("\n").contains("yes")
    }

    private fun pmOk(result: Shell.Result): Boolean {
        if (!result.isSuccess) return false
        val text = result.out.joinToString("\n") + result.err.joinToString("\n")
        return !text.contains("Failure", ignoreCase = true)
    }

    private fun commitSession(sessionId: String) {
        val result = Shell.cmd("pm install-commit $sessionId").exec()
        val stdout = result.out.joinToString("\n")
        if (!result.isSuccess || !stdout.contains("Success", ignoreCase = true)) {
            throw RuntimeException(stdout.ifBlank { joinErr(result) }.ifBlank { "install-commit failed" })
        }
    }

    private fun extractSessionId(text: String): String? {
        val regex = Regex("""session\s*\[(\d+)]""", RegexOption.IGNORE_CASE)
        return regex.find(text)?.groupValues?.getOrNull(1)
    }

    private fun joinErr(result: Shell.Result): String =
        result.err.joinToString("\n").ifBlank { result.out.joinToString("\n") }

    private fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
