package app.pwhs.core.install

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import app.pwhs.core.data.local.SharedPrefsKeys
import app.pwhs.core.data.local.dataStore
import app.pwhs.core.util.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import ru.solrudev.ackpine.splits.Apk
import ru.solrudev.ackpine.splits.ApkSplits.validate
import ru.solrudev.ackpine.splits.CloseableSequence
import ru.solrudev.ackpine.splits.SplitPackage.Companion.toSplitPackage
import ru.solrudev.ackpine.splits.ZippedApkSplits
import ru.solrudev.ackpine.splits.get
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * Silent installer for rooted devices. APK bytes go straight into
 * `pm install-write` — either as a path the root shell can already read, or on
 * that command's stdin. Nothing is written into this app's data/cache, and
 * nothing is staged under `/data/local/tmp`.
 *
 * `pm install-write -S` needs a length. If the source does not report one, the
 * stream is read once to count bytes, then streamed. If stdin streaming fails,
 * the install fails; there is no on-disk fallback.
 */
class RootInstaller(private val context: Context) {

    private companion object {
        val SESSION_ID = Regex("""session\s*\[(\d+)]""", RegexOption.IGNORE_CASE)
        const val WRITE_TIMEOUT_SEC = 600L
    }

    private class SplitPayload(
        val sessionName: String,
        /** -1 when the length is not known up front. */
        val size: Long,
        /** Absolute path already readable by uid 0, or null to stream [open]. */
        val directPath: String?,
        val open: () -> InputStream,
    )

    /**
     * Install from [uri]. [isBundle] true feeds each split APK into one session.
     * [onProgress] is 0f..1f across the byte write; commit is the remainder.
     */
    suspend fun install(
        uri: Uri,
        isBundle: Boolean,
        onProgress: (Float) -> Unit = {},
    ): ApkInstaller.Result = withContext(Dispatchers.IO) {
        try {
            val prefs = context.dataStore.data.first()
            val replace = prefs[SharedPrefsKeys.TV_ROOT_REPLACE] ?: true
            val downgrade = prefs[SharedPrefsKeys.TV_ROOT_DOWNGRADE] ?: false
            val grant = prefs[SharedPrefsKeys.TV_ROOT_GRANT] ?: false
            val test = prefs[SharedPrefsKeys.TV_ROOT_TEST] ?: false
            val allUsers = prefs[SharedPrefsKeys.TV_ROOT_ALL_USERS] ?: false

            val splits = collectSplits(uri, isBundle)
            require(splits.isNotEmpty()) { "No APK found to install" }

            val sessionId = createSession(replace, downgrade, grant, test, allUsers)
            val knownTotal = splits.sumOf { it.size.coerceAtLeast(0L) }
            var written = 0L
            splits.forEachIndexed { idx, split ->
                writeSplit(sessionId, split) { n ->
                    written += n
                    val fraction = if (knownTotal > 0L) {
                        (written.toFloat() / knownTotal).coerceIn(0f, 1f)
                    } else {
                        (idx + 1f) / splits.size
                    }
                    onProgress(0.95f * fraction)
                }
            }
            commitSession(sessionId)
            onProgress(1f)
            ApkInstaller.Result.Success
        } catch (t: Throwable) {
            ApkInstaller.Result.Failure(t.message ?: t::class.java.simpleName)
        }
    }

    private fun collectSplits(uri: Uri, isBundle: Boolean): List<SplitPayload> {
        if (!isBundle) return listOf(payloadFromUri(uri, "base"))

        // Same order as the original installer: compatible splits first, raw zip only if that fails.
        val fromAckpine = runCatching { payloadsFromAckpine(uri) }.getOrDefault(emptyList())
        if (fromAckpine.isNotEmpty()) return fromAckpine

        val fromZip = runCatching { payloadsFromZip(uri) }.getOrDefault(emptyList())
        if (fromZip.isNotEmpty()) return fromZip

        if (runCatching { ZipPackageInspector.inspect(context, uri).hasRootManifest }.getOrDefault(false)) {
            return listOf(payloadFromUri(uri, "base"))
        }
        error("No APK found in archive")
    }

    private fun payloadsFromAckpine(uri: Uri): List<SplitPayload> {
        val splitPackage = ZippedApkSplits.getApksForUri(uri, context)
            .validate()
            .toSplitPackage()
            .filterCompatible(context)
        val sequence = splitPackage.get()
        val entries = try {
            sequence.toList()
        } finally {
            (sequence as? CloseableSequence<*>)?.close()
        }
        return entries.mapNotNull { entry ->
            val apk = entry.apk
            val sessionName = if (apk is Apk.Base) {
                "base"
            } else {
                apk.name.substringAfterLast('/').removeSuffix(".apk").ifBlank { "split" }
            }
            val streamUri = apk.uri
            val size = when {
                apk.size > 0L -> apk.size
                else -> querySize(streamUri)
            }
            payloadFromUri(streamUri, sessionName, size)
        }
    }

    /** Names and sizes only — bytes stay in the archive until [writeSplit]. */
    private fun payloadsFromZip(uri: Uri): List<SplitPayload> {
        data class ZipApk(val rawName: String, val size: Long, val ordinal: Int)

        val found = mutableListOf<ZipApk>()
        ZipInputStream(openInput(uri).buffered()).use { zip ->
            var entry = zip.nextEntry
            var ordinal = 0
            while (entry != null) {
                val rawName = entry.name.substringAfterLast('/')
                if (!entry.isDirectory && rawName.endsWith(".apk", ignoreCase = true)) {
                    found += ZipApk(rawName, entry.size, ordinal)
                    ordinal++
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        if (found.isEmpty()) return emptyList()

        val baseIndex = found.indexOfFirst { it.rawName.equals("base.apk", ignoreCase = true) }
            .let { if (it >= 0) it else 0 }
        var splitIndex = 1
        return found.mapIndexed { index, apk ->
            val sessionName = when {
                index == baseIndex -> "base"
                apk.rawName.startsWith("split_", ignoreCase = true) ->
                    apk.rawName.removeSuffix(".apk")
                else -> "split_${splitIndex++}"
            }
            SplitPayload(
                sessionName = sessionName,
                size = apk.size,
                directPath = null,
                open = { openZipEntry(uri, apk.ordinal) },
            )
        }
    }

    private fun openZipEntry(uri: Uri, ordinal: Int): InputStream {
        val zip = ZipInputStream(openInput(uri).buffered())
        var seen = 0
        var entry = zip.nextEntry
        while (entry != null) {
            val rawName = entry.name.substringAfterLast('/')
            if (!entry.isDirectory && rawName.endsWith(".apk", ignoreCase = true)) {
                if (seen == ordinal) return zip
                seen++
            }
            zip.closeEntry()
            entry = zip.nextEntry
        }
        zip.close()
        throw IllegalStateException("APK entry $ordinal missing")
    }

    private fun payloadFromUri(uri: Uri, sessionName: String, knownSize: Long = querySize(uri)): SplitPayload {
        val path = if (uri.scheme == "file") uri.path else null
        return SplitPayload(
            sessionName = sessionName,
            size = knownSize,
            directPath = path,
            open = { openInput(uri) },
        )
    }

    private fun querySize(uri: Uri): Long {
        if (uri.scheme == "file") {
            val path = uri.path ?: return -1L
            val len = File(path).length()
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

    private fun openInput(uri: Uri) =
        context.contentResolver.openInputStream(uri) ?: throw IllegalStateException("Cannot open $uri")

    private suspend fun createSession(
        replace: Boolean,
        downgrade: Boolean,
        grant: Boolean,
        test: Boolean,
        allUsers: Boolean,
    ): String {
        val flags = buildString {
            if (replace) append(" -r")
            if (downgrade) append(" -d")
            if (grant) append(" -g")
            if (test) append(" -t")
            if (allUsers) append(" --user 0")
        }
        val r = RootShell.exec("pm install-create$flags")
        if (!r.isSuccess) throw RuntimeException("pm install-create failed: ${r.output.trim()}")
        return SESSION_ID.find(r.output)?.groupValues?.get(1)
            ?: throw RuntimeException("Could not parse session id from: ${r.output.trim()}")
    }

    private suspend fun writeSplit(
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

    private suspend fun rootCanRead(path: String): Boolean {
        val r = RootShell.exec("[ -r ${shQuote(path)} ] && echo yes")
        return r.isSuccess && r.output.contains("yes")
    }

    private suspend fun writeByPath(sessionId: String, name: String, size: Long, path: String) {
        val q = shQuote(path)
        var r = RootShell.exec("pm install-write -S $size $sessionId $name $q")
        if (!pmOk(r.exitCode, r.output)) {
            r = RootShell.exec("cat $q | pm install-write -S $size $sessionId $name -")
        }
        if (!pmOk(r.exitCode, r.output)) {
            throw RuntimeException("pm install-write failed for $name: ${r.output.trim()}")
        }
    }

    /**
     * Feed APK bytes to `pm install-write` without a second copy on disk.
     * Mirrors InstallerX: the privileged side consumes a stream, not a staged file in our data dir.
     */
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
                process.outputStream.use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        onBytes(n)
                    }
                }
            }
        } catch (t: Throwable) {
            destroy(process)
            throw t
        }
        val output = finish(process, cmd)
        if (!pmOk(process.exitValue(), output)) {
            throw RuntimeException("pm install-write failed for $name: ${output.trim()}")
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

    private fun pmOk(exitCode: Int, output: String): Boolean =
        exitCode == 0 && !output.contains("Failure", ignoreCase = true)

    private suspend fun commitSession(sessionId: String) {
        val r = RootShell.exec("pm install-commit $sessionId")
        if (!pmOk(r.exitCode, r.output) || !r.output.contains("Success", ignoreCase = true)) {
            throw RuntimeException(r.output.trim().ifBlank { "pm install-commit failed" })
        }
    }

    private fun shQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
