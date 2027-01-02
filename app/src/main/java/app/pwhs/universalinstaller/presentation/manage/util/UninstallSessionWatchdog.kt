package app.pwhs.universalinstaller.presentation.manage.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.pwhs.universalinstaller.util.CustomShellExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ru.solrudev.ackpine.session.Session
import ru.solrudev.ackpine.session.await
import ru.solrudev.ackpine.uninstaller.UninstallFailure
import timber.log.Timber
import java.util.Locale

internal sealed interface SystemUninstallOutcome {
    data object Succeeded : SystemUninstallOutcome
    data class Failed(val reason: String) : SystemUninstallOutcome
}

internal object UninstallSessionWatchdog {

    private val VALID_PACKAGE_REGEX = Regex("^[A-Za-z0-9._]+$")
    private val XIAOMI_BRANDS = setOf("xiaomi", "redmi", "poco")

    private const val CUSTOM_TIMEOUT_SECONDS = 45L
    private const val INITIAL_POLL_DELAY_MS = 2_000L
    private const val POLL_INTERVAL_MS = 1_500L
    private const val POST_REMOVAL_GRACE_MS = 1_500L
    private const val DEFAULT_HARD_TIMEOUT_MS = 120_000L

    fun buildCustomUninstallCommand(
        packageName: String,
        keepData: Boolean,
        allUsers: Boolean,
    ): String {
        require(VALID_PACKAGE_REGEX.matches(packageName)) {
            "Refusing to shell out with suspicious package name: $packageName"
        }
        return buildString {
            append("pm uninstall ")
            if (keepData) append("-k ")
            if (!allUsers) append("--user 0 ")
            append(packageName)
        }
    }

    fun isCustomUninstallSuccess(result: CustomShellExecutor.Result): Boolean {
        return result.isSuccess && result.out.any { it.contains("Success", ignoreCase = true) }
    }

    suspend fun uninstallViaCustomShell(
        context: Context,
        packageName: String,
        keepData: Boolean,
        allUsers: Boolean,
    ): Result<String> {
        val cmd = runCatching {
            buildCustomUninstallCommand(packageName, keepData, allUsers)
        }.getOrElse { return Result.failure(it) }

        val result = CustomShellExecutor.exec(context, cmd, timeoutSeconds = CUSTOM_TIMEOUT_SECONDS)
        if (isCustomUninstallSuccess(result)) {
            return Result.success(result.text.ifBlank { "Success" })
        }
        if (result.isSuccess && !isPackageInstalled(context, packageName)) {
            return Result.success(result.text.ifBlank { "Success" })
        }
        val errMsg = result.text.ifBlank { "Custom shell uninstall failed (exit ${result.code})" }
        return Result.failure(RuntimeException(errMsg))
    }

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Exception) {
            true
        }
    }

    fun shouldPreferIntentBasedUninstaller(context: Context): Boolean {
        if (ManageUninstallHelper.isSelfDefaultUninstaller(context)) return true
        return isMiuiOrXiaomiInstaller(context)
    }

    private fun isMiuiOrXiaomiInstaller(context: Context): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase(Locale.ROOT)
        val brand = Build.BRAND.orEmpty().lowercase(Locale.ROOT)
        if (manufacturer in XIAOMI_BRANDS || brand in XIAOMI_BRANDS) return true
        val fallbackPkg = ManageUninstallHelper.findFallbackUninstallerComponent(context)?.packageName.orEmpty()
        return fallbackPkg.contains("miui", ignoreCase = true)
    }

    suspend fun awaitSystemUninstallSession(
        context: Context,
        packageName: String,
        session: Session<UninstallFailure>,
        hardTimeoutMs: Long = DEFAULT_HARD_TIMEOUT_MS,
    ): SystemUninstallOutcome {
        val appContext = context.applicationContext
        val packageRemoved = CompletableDeferred<Unit>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_PACKAGE_REMOVED) return
                val pkg = intent.data?.schemeSpecificPart ?: return
                if (pkg != packageName) return
                val isReplacing = intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                if (!isReplacing) {
                    packageRemoved.complete(Unit)
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply {
            addDataScheme("package")
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            true
        }.getOrDefault(false)

        try {
            val outcome = withTimeoutOrNull(hardTimeoutMs) {
                coroutineScope {
                    val sessionDeferred = async {
                        runCatching { session.await() }
                    }
                    val removalWatcher = async(Dispatchers.IO) {
                        val pollJob = async {
                            delay(INITIAL_POLL_DELAY_MS)
                            while (isPackageInstalled(appContext, packageName)) {
                                delay(POLL_INTERVAL_MS)
                            }
                        }
                        try {
                            select<Unit> {
                                packageRemoved.onAwait { }
                                pollJob.onAwait { }
                            }
                        } finally {
                            pollJob.cancel()
                        }
                    }

                    val sessionWon = select<Boolean> {
                        sessionDeferred.onAwait { true }
                        removalWatcher.onAwait { false }
                    }

                    if (sessionWon) {
                        removalWatcher.cancel()
                        val res = sessionDeferred.await()
                        res.fold(
                            onSuccess = { state ->
                                when (state) {
                                    Session.State.Succeeded -> SystemUninstallOutcome.Succeeded
                                    is Session.State.Failed -> {
                                        if (!isPackageInstalled(appContext, packageName)) {
                                            SystemUninstallOutcome.Succeeded
                                        } else {
                                            val reason = state.failure.message?.takeIf { it.isNotBlank() }
                                                ?: "Uninstall failed (no reason reported)"
                                            SystemUninstallOutcome.Failed(reason)
                                        }
                                    }
                                }
                            },
                            onFailure = { err ->
                                if (err is CancellationException) throw err
                                if (!isPackageInstalled(appContext, packageName)) {
                                    SystemUninstallOutcome.Succeeded
                                } else {
                                    SystemUninstallOutcome.Failed(err.message ?: "Uninstall failed")
                                }
                            },
                        )
                    } else {
                        val settled = withTimeoutOrNull(POST_REMOVAL_GRACE_MS) {
                            sessionDeferred.await()
                        }
                        if (settled == null) {
                            Timber.w(
                                "System uninstall session hung after %s was removed; cancelling session",
                                packageName,
                            )
                            runCatching { session.cancel() }
                            sessionDeferred.cancel()
                        }
                        SystemUninstallOutcome.Succeeded
                    }
                }
            }

            if (outcome != null) return outcome

            if (!withContext(Dispatchers.IO) { isPackageInstalled(appContext, packageName) }) {
                Timber.w("System uninstall timed out after %s was already removed; treating as success", packageName)
                runCatching { session.cancel() }
                return SystemUninstallOutcome.Succeeded
            }
            Timber.w("System uninstall timed out for %s after %dms; cancelling session", packageName, hardTimeoutMs)
            runCatching { session.cancel() }
            return SystemUninstallOutcome.Failed("Uninstall timed out")
        } finally {
            if (registered) {
                runCatching { appContext.unregisterReceiver(receiver) }
            }
        }
    }
}
