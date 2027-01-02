package app.pwhs.universalinstaller.presentation.manage.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import app.pwhs.core.data.local.dataStore
import app.pwhs.universalinstaller.data.local.UninstallLogDao
import app.pwhs.universalinstaller.data.local.UninstallLogEntity
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.domain.provider.PrivilegedExecutor
import app.pwhs.universalinstaller.domain.provider.PrivilegedProvider
import app.pwhs.universalinstaller.presentation.install.controller.InstallerBackendFactory
import app.pwhs.universalinstaller.presentation.install.controller.ShizukuShellExecutor
import app.pwhs.universalinstaller.presentation.install.controller.SystemAppMethod
import app.pwhs.universalinstaller.presentation.manage.SystemAppPrompt
import app.pwhs.universalinstaller.presentation.manage.UninstallNotifier
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import app.pwhs.universalinstaller.telemetry.Telemetry
import app.pwhs.universalinstaller.telemetry.TelemetryEvents
import kotlinx.coroutines.flow.first
import ru.solrudev.ackpine.libsu.libsu
import ru.solrudev.ackpine.privileged.TargetUser
import ru.solrudev.ackpine.session.Session
import ru.solrudev.ackpine.session.await
import ru.solrudev.ackpine.session.parameters.Confirmation
import ru.solrudev.ackpine.shizuku.shizuku
import ru.solrudev.ackpine.uninstaller.PackageUninstaller
import ru.solrudev.ackpine.uninstaller.createSession
import ru.solrudev.ackpine.uninstaller.parameters.UninstallerType
import timber.log.Timber

data class UninstallOptions(
    val useShizuku: Boolean = false,
    val useRoot: Boolean = false,
    val useCustomAuthorizer: Boolean = false,
    val keepData: Boolean = false,
    val allUsers: Boolean = false,
)

object ManageUninstallHelper {

    @Suppress("DEPRECATION")
    private val UNINSTALL_ACTIONS = arrayOf(Intent.ACTION_UNINSTALL_PACKAGE, Intent.ACTION_DELETE)

    fun isSelfDefaultUninstaller(context: Context): Boolean {
        val probeUri = "package:app.pwhs.universalinstaller.probe".toUri()
        val pm = context.packageManager
        val selfPkg = context.packageName
        return UNINSTALL_ACTIONS.any { action ->
            val probe = Intent(action).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                data = probeUri
            }
            val resolved = runCatching {
                pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }.getOrNull()
            resolved?.activityInfo?.packageName == selfPkg
        }
    }

    fun findFallbackUninstallerComponent(context: Context): ComponentName? {
        val probeUri = "package:app.pwhs.universalinstaller.probe".toUri()
        val pm = context.packageManager
        val selfPkg = context.packageName
        val candidates = mutableListOf<ComponentName>()
        for (action in UNINSTALL_ACTIONS) {
            val probe = Intent(action).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                data = probeUri
            }
            val list = runCatching {
                pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }.getOrDefault(emptyList())
            for (info in list) {
                val ai = info.activityInfo ?: continue
                if (ai.packageName == selfPkg || ai.packageName == "android" || !ai.enabled) continue
                val cn = ComponentName(ai.packageName, ai.name)
                if (cn !in candidates) candidates += cn
            }
        }
        return candidates.firstOrNull { it.packageName.contains("packageinstaller", ignoreCase = true) }
            ?: candidates.firstOrNull()
    }

    suspend fun readUninstallOptions(context: Context): UninstallOptions {
        return try {
            val prefs = context.dataStore.data.first()
            val useShizuku = prefs[PreferencesKeys.USE_SHIZUKU] ?: false
            val useRoot = prefs[PreferencesKeys.USE_ROOT] ?: false
            val useCustomAuthorizer = prefs[PreferencesKeys.USE_CUSTOM_AUTHORIZER] ?: false
            val isPrivileged = useShizuku || useRoot || useCustomAuthorizer
            UninstallOptions(
                useShizuku = useShizuku,
                useRoot = useRoot,
                useCustomAuthorizer = useCustomAuthorizer,
                keepData = isPrivileged && (prefs[PreferencesKeys.SHIZUKU_UNINSTALL_KEEP_DATA] ?: false),
                allUsers = isPrivileged && (prefs[PreferencesKeys.SHIZUKU_UNINSTALL_ALL_USERS] ?: false),
            )
        } catch (_: Exception) {
            UninstallOptions()
        }
    }

    suspend fun uninstallSingle(
        context: Context,
        packageName: String,
        appName: String,
        packageUninstaller: PackageUninstaller,
        uninstallLogDao: UninstallLogDao,
        notifier: UninstallNotifier,
        onSuccess: () -> Unit,
    ): Boolean {
        val opts = readUninstallOptions(context)
        val notifId = notifier.notifySingleStart(appName)
        var ok = false
        try {
            ok = performUninstall(context, packageName, appName, opts, packageUninstaller, uninstallLogDao)
            if (ok) onSuccess()
            return ok
        } finally {
            notifier.notifySingleResult(notifId, appName, success = ok)
        }
    }

    suspend fun runBatchUninstall(
        context: Context,
        packages: List<String>,
        apps: List<InstalledApp>,
        packageUninstaller: PackageUninstaller,
        uninstallLogDao: UninstallLogDao,
        notifier: UninstallNotifier,
        onAppRemoved: (String) -> Unit,
    ) {
        Telemetry.feature(TelemetryEvents.FEATURE_UNINSTALL)
        val opts = readUninstallOptions(context)
        val total = packages.size
        val notifId = notifier.notifyBatchStart(total)
        var successful = 0
        var failed = 0
        val lookup = apps.associateBy { it.packageName }
        try {
            packages.forEachIndexed { index, pkg ->
                val appName = lookup[pkg]?.appName ?: pkg
                notifier.notifyBatchProgress(notifId, completed = index, total = total, currentAppName = appName)
                val ok = performUninstall(context, pkg, appName, opts, packageUninstaller, uninstallLogDao)
                if (ok) {
                    successful++
                    onAppRemoved(pkg)
                } else {
                    failed++
                }
            }
        } finally {
            val remainingFailed = (total - successful - failed).coerceAtLeast(0)
            notifier.notifyBatchDone(notifId, successful = successful, failed = failed + remainingFailed)
        }
    }

    suspend fun handleSystemAppPromptConfirmation(
        context: Context,
        prompt: SystemAppPrompt,
        systemMethod: SystemAppMethod?,
        privilegedProvider: PrivilegedProvider,
        packageUninstaller: PackageUninstaller,
        uninstallLogDao: UninstallLogDao,
        backendFactory: InstallerBackendFactory,
        notifier: UninstallNotifier,
        apps: List<InstalledApp>,
        onAppRemoved: (String) -> Unit,
    ) {
        val executor = privilegedProvider.resolveExecutor()
        when (prompt) {
            is SystemAppPrompt.Single -> {
                if (systemMethod == null || executor == null) return
                val notifId = notifier.notifySingleStart(prompt.appName)
                val ok = performSystemUninstall(
                    prompt.pkg, prompt.appName, systemMethod, executor, backendFactory, packageUninstaller, uninstallLogDao
                )
                if (ok) onAppRemoved(prompt.pkg)
                notifier.notifySingleResult(notifId, prompt.appName, success = ok)
            }
            is SystemAppPrompt.Batch -> {
                val userPkgs = prompt.userApps.map { it.first }
                val systemPkgs = prompt.systemApps
                val runSystem = systemMethod != null && executor != null
                val totalToRun = userPkgs.size + (if (runSystem) systemPkgs.size else 0)
                if (totalToRun == 0) return
                val notifId = notifier.notifyBatchStart(totalToRun)
                var successful = 0
                var failed = 0
                var processed = 0

                val opts = readUninstallOptions(context)
                val lookup = apps.associateBy { it.packageName }
                for (pkg in userPkgs) {
                    val name = lookup[pkg]?.appName ?: pkg
                    notifier.notifyBatchProgress(notifId, completed = processed, total = totalToRun, currentAppName = name)
                    val ok = performUninstall(context, pkg, name, opts, packageUninstaller, uninstallLogDao)
                    if (ok) {
                        successful++
                        onAppRemoved(pkg)
                    } else {
                        failed++
                    }
                    processed++
                }
                if (runSystem) {
                    for ((pkg, name) in systemPkgs) {
                        notifier.notifyBatchProgress(notifId, completed = processed, total = totalToRun, currentAppName = name)
                        val ok = performSystemUninstall(pkg, name, systemMethod, executor, backendFactory, packageUninstaller, uninstallLogDao)
                        if (ok) {
                            successful++
                            onAppRemoved(pkg)
                        } else {
                            failed++
                        }
                        processed++
                    }
                }
                notifier.notifyBatchDone(notifId, successful = successful, failed = failed)
            }
            is SystemAppPrompt.PrivilegedRequired -> {
                if (prompt.userAppsAvailable.isNotEmpty()) {
                    runBatchUninstall(
                        context, prompt.userAppsAvailable, apps, packageUninstaller, uninstallLogDao, notifier, onAppRemoved
                    )
                }
            }
        }
    }

    suspend fun performUninstall(
        context: Context,
        packageName: String,
        appName: String,
        opts: UninstallOptions,
        packageUninstaller: PackageUninstaller,
        uninstallLogDao: UninstallLogDao,
        backendFactory: InstallerBackendFactory? = null,
    ): Boolean {
        if (!opts.useShizuku && !opts.useRoot && opts.useCustomAuthorizer) {
            val result = UninstallSessionWatchdog.uninstallViaCustomShell(
                context = context,
                packageName = packageName,
                keepData = opts.keepData,
                allUsers = opts.allUsers,
            )
            return if (result.isSuccess) {
                Timber.d("Custom shell uninstalled $packageName successfully")
                saveLog(uninstallLogDao, packageName, appName, success = true, errorMessage = null)
                true
            } else {
                val err = result.exceptionOrNull()?.message ?: "Custom shell uninstall failed"
                Timber.e("Custom shell uninstall failed for $packageName: $err")
                saveLog(uninstallLogDao, packageName, appName, success = false, errorMessage = err)
                false
            }
        }

        val isSystemUninstaller = !opts.useShizuku && !opts.useRoot && !opts.useCustomAuthorizer
        val useIntentBased = isSystemUninstaller &&
            UninstallSessionWatchdog.shouldPreferIntentBasedUninstaller(context)
        try {
            val session = packageUninstaller.createSession(packageName) {
                confirmation = Confirmation.IMMEDIATE
                if (useIntentBased) {
                    // Self-default uninstaller or MIUI/HyperOS packageinstaller may not emit
                    // PackageInstaller's status broadcast after completion, causing session.await()
                    // to hang indefinitely. INTENT_BASED uses EXTRA_RETURN_RESULT instead.
                    uninstallerType = UninstallerType.INTENT_BASED
                }
                if (opts.useShizuku) {
                    shizuku {
                        keepData = opts.keepData
                        allUsers = opts.allUsers
                    }
                } else if (opts.useRoot) {
                    libsu {
                        keepData = opts.keepData
                        allUsers = opts.allUsers
                    }
                }
            }
            if (isSystemUninstaller) {
                return when (
                    val outcome = UninstallSessionWatchdog.awaitSystemUninstallSession(
                        context = context,
                        packageName = packageName,
                        session = session,
                    )
                ) {
                    SystemUninstallOutcome.Succeeded -> {
                        Timber.d("Uninstalled $packageName successfully")
                        saveLog(uninstallLogDao, packageName, appName, success = true, errorMessage = null)
                        true
                    }
                    is SystemUninstallOutcome.Failed -> {
                        saveLog(uninstallLogDao, packageName, appName, success = false, errorMessage = outcome.reason)
                        false
                    }
                }
            }
            when (val result = session.await()) {
                Session.State.Succeeded -> {
                    Timber.d("Uninstalled $packageName successfully")
                    saveLog(uninstallLogDao, packageName, appName, success = true, errorMessage = null)
                    return true
                }
                is Session.State.Failed -> {
                    val reason = result.failure.message?.takeIf { it.isNotBlank() }
                        ?: "Uninstall failed (no reason reported)"
                    Timber.w("Ackpine uninstall failed for $packageName: $reason. Trying privileged shell fallback...")
                    return fallbackPrivilegedUninstall(packageName, appName, opts, backendFactory, uninstallLogDao, reason)
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Ackpine session error for $packageName. Trying privileged shell fallback...")
            return fallbackPrivilegedUninstall(packageName, appName, opts, backendFactory, uninstallLogDao, e.message ?: "Exception")
        }
    }

    private suspend fun fallbackPrivilegedUninstall(
        packageName: String,
        appName: String,
        opts: UninstallOptions,
        backendFactory: InstallerBackendFactory?,
        uninstallLogDao: UninstallLogDao,
        previousError: String,
    ): Boolean {
        if (!opts.useRoot && !opts.useShizuku) {
            saveLog(uninstallLogDao, packageName, appName, success = false, errorMessage = previousError)
            return false
        }
        val shellResult = if (opts.useRoot && backendFactory != null) {
            backendFactory.uninstallPackageViaRoot(packageName, opts.keepData, opts.allUsers)
        } else if (opts.useShizuku) {
            ShizukuShellExecutor.uninstallPackage(packageName, opts.keepData, opts.allUsers)
        } else {
            Result.failure(IllegalStateException("No privileged backend available"))
        }

        return if (shellResult.isSuccess) {
            Timber.d("Privileged shell fallback uninstalled $packageName successfully")
            saveLog(uninstallLogDao, packageName, appName, success = true, errorMessage = null)
            true
        } else {
            val err = shellResult.exceptionOrNull()?.message ?: previousError
            Timber.e("Privileged shell fallback failed for $packageName: $err")
            saveLog(uninstallLogDao, packageName, appName, success = false, errorMessage = err)
            false
        }
    }

    suspend fun performSystemUninstall(
        packageName: String,
        appName: String,
        method: SystemAppMethod,
        executor: PrivilegedExecutor,
        backendFactory: InstallerBackendFactory,
        packageUninstaller: PackageUninstaller,
        uninstallLogDao: UninstallLogDao,
    ): Boolean {
        if (method == SystemAppMethod.UninstallForUser0) {
            try {
                val session = packageUninstaller.createSession(packageName) {
                    confirmation = Confirmation.IMMEDIATE
                    when (executor) {
                        PrivilegedExecutor.Shizuku -> {
                            shizuku {
                                systemApp = true
                                targetUser = TargetUser(0)
                            }
                        }
                        PrivilegedExecutor.Root -> {
                            libsu {
                                systemApp = true
                                targetUser = TargetUser(0)
                            }
                        }
                    }
                }
                when (val ackResult = session.await()) {
                    Session.State.Succeeded -> {
                        Timber.d("System app removed via Ackpine $executor/$method: $packageName")
                        saveLog(uninstallLogDao, packageName, appName, success = true, errorMessage = null)
                        return true
                    }
                    is Session.State.Failed -> {
                        val reason = ackResult.failure.message?.takeIf { it.isNotBlank() }
                        Timber.w("Ackpine system app uninstall failed ($executor/$method) for $packageName: $reason, falling back to shell")
                    }
                }
            } catch (e: Exception) {
                Timber.w(e, "Ackpine system app uninstall error for $packageName, falling back to shell")
            }
        }

        val result = when (executor) {
            PrivilegedExecutor.Root -> backendFactory.uninstallSystemAppViaRoot(packageName, method)
            PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.uninstallSystemApp(packageName, method)
        }
        return if (result.isSuccess) {
            Timber.d("System app removed via shell $executor/$method: $packageName")
            saveLog(uninstallLogDao, packageName, appName, success = true, errorMessage = null)
            true
        } else {
            val err = result.exceptionOrNull()?.message ?: "Privileged shell command failed"
            Timber.e("System app removal failed ($executor/$method) for $packageName: $err")
            saveLog(uninstallLogDao, packageName, appName, success = false, errorMessage = err)
            false
        }
    }

    fun partitionByKind(
        packages: List<String>,
        apps: List<InstalledApp>,
    ): Pair<List<Pair<String, String>>, List<Pair<String, String>>> {
        val lookup = apps.associateBy { it.packageName }
        val system = mutableListOf<Pair<String, String>>()
        val user = mutableListOf<Pair<String, String>>()
        for (pkg in packages) {
            val app = lookup[pkg]
            val entry = pkg to (app?.appName ?: pkg)
            if (app?.isSystemApp == true) system += entry else user += entry
        }
        return system to user
    }

    private suspend fun saveLog(
        dao: UninstallLogDao,
        packageName: String,
        appName: String,
        success: Boolean,
        errorMessage: String?,
    ) {
        try {
            dao.insert(
                UninstallLogEntity(
                    packageName = packageName,
                    appName = appName,
                    success = success,
                    errorMessage = errorMessage,
                )
            )
        } catch (e: Exception) {
            Timber.e(e, "Failed to persist uninstall log")
        }
    }
}
