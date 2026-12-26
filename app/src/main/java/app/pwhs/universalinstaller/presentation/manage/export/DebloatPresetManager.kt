package app.pwhs.universalinstaller.presentation.manage.export

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import app.pwhs.universalinstaller.R
import app.pwhs.universalinstaller.domain.model.InstalledApp
import app.pwhs.universalinstaller.domain.provider.PrivilegedExecutor
import app.pwhs.universalinstaller.domain.provider.PrivilegedProvider
import app.pwhs.universalinstaller.presentation.install.controller.InstallerBackendFactory
import app.pwhs.universalinstaller.presentation.install.controller.ShizukuShellExecutor
import app.pwhs.universalinstaller.presentation.install.controller.SystemAppMethod
import app.pwhs.universalinstaller.presentation.manage.PrivilegedActionResult
import app.pwhs.universalinstaller.presentation.setting.security.util.SystemInstallerManager
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class DebloatPreset(
    val device: String,
    val sdkInt: Int,
    val createdAt: Long,
    val disabledPackages: List<String>,
    val uninstalledPackages: List<String>,
) {
    val allPackages: List<String> get() = (disabledPackages + uninstalledPackages).distinct()
}

enum class DebloatApplyAction {
    Disable,
    UninstallForUser0,
    Restore,
}

object DebloatPresetManager {

    private val CORE_PROTECTED_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.providers.settings",
    ) + SystemInstallerManager.SYSTEM_INSTALLER_PACKAGES

    fun exportPresetJson(
        apps: List<InstalledApp>,
        uninstalledPackages: List<String> = emptyList(),
        createdAtMillis: Long = System.currentTimeMillis(),
        deviceLabel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): String {
        val disabled = apps.filter { !it.enabled }.map { it.packageName }.sorted()
        val uninstalled = uninstalledPackages.distinct().sorted()
        return JSONObject().apply {
            put("schema", "universal_installer_debloat_preset_v1")
            put("device", deviceLabel)
            put("sdkInt", sdkInt)
            put("createdAt", createdAtMillis)
            put("disabledPackages", JSONArray(disabled))
            put("uninstalledPackages", JSONArray(uninstalled))
        }.toString(2)
    }

    fun parsePresetJson(raw: String): Result<DebloatPreset> = runCatching {
        val obj = JSONObject(raw)
        val disabled = obj.optJSONArray("disabledPackages").toStringList()
        val uninstalled = obj.optJSONArray("uninstalledPackages").toStringList()
        val genericPackages = obj.optJSONArray("packages").toStringList()
        val mergedDisabled = (disabled + genericPackages).distinct()
        require(mergedDisabled.isNotEmpty() || uninstalled.isNotEmpty()) {
            "Preset contains no packages"
        }
        DebloatPreset(
            device = obj.optString("device", ""),
            sdkInt = obj.optInt("sdkInt", 0),
            createdAt = obj.optLong("createdAt", 0L),
            disabledPackages = mergedDisabled,
            uninstalledPackages = uninstalled,
        )
    }

    fun protectedPackages(context: Context): Set<String> {
        val homePkg = runCatching {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved?.activityInfo?.packageName
        }.getOrNull()
        return buildSet {
            addAll(CORE_PROTECTED_PACKAGES)
            add(context.packageName)
            if (!homePkg.isNullOrBlank()) add(homePkg)
        }
    }

    suspend fun applyPreset(
        context: Context,
        packages: List<String>,
        action: DebloatApplyAction,
        privilegedProvider: PrivilegedProvider,
        backendFactory: InstallerBackendFactory,
    ): PrivilegedActionResult {
        val executor = privilegedProvider.resolveExecutor()
            ?: return PrivilegedActionResult.Failure(context.getString(R.string.manage_privileged_unavailable))

        val protected = protectedPackages(context)
        val safePackages = packages.filter { it !in protected && it.matches(Regex("^[A-Za-z0-9._]+$")) }
        if (safePackages.isEmpty()) {
            return PrivilegedActionResult.Failure(context.getString(R.string.debloat_no_eligible_packages))
        }

        var success = 0
        var failed = 0
        for (pkg in safePackages) {
            val res = when (action) {
                DebloatApplyAction.Disable -> when (executor) {
                    PrivilegedExecutor.Root -> backendFactory.setEnabledViaRoot(pkg, false)
                    PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.setEnabled(pkg, false)
                }
                DebloatApplyAction.UninstallForUser0 -> when (executor) {
                    PrivilegedExecutor.Root -> backendFactory.uninstallSystemAppViaRoot(pkg, SystemAppMethod.UninstallForUser0)
                    PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.uninstallSystemApp(pkg, SystemAppMethod.UninstallForUser0)
                }
                DebloatApplyAction.Restore -> {
                    val enableRes = when (executor) {
                        PrivilegedExecutor.Root -> backendFactory.setEnabledViaRoot(pkg, true)
                        PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.setEnabled(pkg, true)
                    }
                    if (enableRes.isSuccess) {
                        enableRes
                    } else {
                        when (executor) {
                            PrivilegedExecutor.Root -> withContext(Dispatchers.IO) {
                                val r = Shell.cmd("pm install-existing --user 0 $pkg").exec()
                                if (r.isSuccess) Result.success(r.out.joinToString("\n"))
                                else Result.failure(RuntimeException(r.err.joinToString("\n")))
                            }
                            PrivilegedExecutor.Shizuku -> ShizukuShellExecutor.installExisting(pkg)
                        }
                    }
                }
            }
            if (res.isSuccess) success++ else failed++
        }

        val label = context.getString(
            when (action) {
                DebloatApplyAction.Disable -> R.string.manage_action_disable
                DebloatApplyAction.UninstallForUser0 -> R.string.debloat_action_uninstall
                DebloatApplyAction.Restore -> R.string.debloat_action_restore
            }
        )
        return if (failed == 0) {
            PrivilegedActionResult.Success(context.getString(R.string.manage_batch_result_success, label, success))
        } else {
            PrivilegedActionResult.Failure(context.getString(R.string.manage_batch_result_partial, label, success, failed))
        }
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList(length()) {
            for (i in 0 until length()) {
                optString(i).trim().takeIf { it.isNotEmpty() }?.let { add(it) }
            }
        }
    }
}
