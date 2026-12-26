package app.pwhs.universalinstaller.presentation.setting.security.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import app.pwhs.universalinstaller.presentation.install.controller.ShizukuShellExecutor
import app.pwhs.universalinstaller.util.HiddenApiHacks
import com.topjohnwu.superuser.Shell
import timber.log.Timber

/**
 * Manages the state of the Android system package installer and other apps'
 * installation permissions using Shizuku or Root privileges.
 */
object SystemInstallerManager {

    private val CANDIDATE_INSTALLERS = listOf(
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
    )

    val SYSTEM_INSTALLER_PACKAGES: Set<String> = setOf(
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.samsung.android.packageinstaller",
        "com.miui.packageinstaller",
        "com.oplus.appdetail",
        "com.coloros.appdetail",
        "com.vivo.appinstaller",
        "com.huawei.appmarket.packageinstaller",
    )

    fun isProtectedSystemInstaller(packageName: String): Boolean =
        packageName in SYSTEM_INSTALLER_PACKAGES

    /**
     * Resolves the primary system package installer on this device.
     */
    fun findSystemPackageInstaller(context: Context): String? {
        val pm = context.packageManager
        for (pkg in CANDIDATE_INSTALLERS) {
            try {
                // Check if package exists even if disabled
                pm.getPackageInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                return pkg
            } catch (_: PackageManager.NameNotFoundException) {
                // Continue searching
            }
        }
        return null
    }

    /**
     * Checks if any known system package installer on this device is currently disabled.
     */
    fun isSystemPackageInstallerDisabled(context: Context): Boolean {
        val pm = context.packageManager
        for (pkg in CANDIDATE_INSTALLERS) {
            val installed = try {
                pm.getPackageInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            if (!installed) continue
            val disabled = try {
                val state = pm.getApplicationEnabledSetting(pkg)
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } catch (_: Throwable) {
                false
            }
            if (disabled) return true
        }
        return false
    }

    /**
     * Re-enables any frozen system package installer on this device using Shizuku or Root.
     * Freezing the system package installer is intentionally no longer supported because it
     * can cause bootloops on Android 13-15 OEM firmwares (e.g. Samsung One UI, Realme UI).
     */
    suspend fun restoreSystemInstaller(
        context: Context,
        isRoot: Boolean,
        isShizuku: Boolean,
    ): Boolean {
        val pm = context.packageManager
        val targets = CANDIDATE_INSTALLERS.filter { pkg ->
            val installed = try {
                pm.getPackageInfo(pkg, PackageManager.MATCH_UNINSTALLED_PACKAGES)
                true
            } catch (_: PackageManager.NameNotFoundException) {
                false
            }
            if (!installed) return@filter false
            try {
                val state = pm.getApplicationEnabledSetting(pkg)
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } catch (_: Throwable) {
                false
            }
        }.ifEmpty {
            listOfNotNull(findSystemPackageInstaller(context))
        }

        if (targets.isEmpty()) return false

        var allSucceeded = true
        for (pkg in targets) {
            var restored = false
            val cmd = "pm enable --user 0 $pkg"

            if (isRoot && Shell.isAppGrantedRoot() == true) {
                val result = Shell.cmd(cmd).exec()
                if (result.isSuccess) {
                    Timber.i("System installer $pkg restored via Root")
                    restored = true
                }
            }

            if (!restored && isShizuku && ShizukuShellExecutor.isReady()) {
                try {
                    HiddenApiHacks.setApplicationEnabledSetting(
                        pkg,
                        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                        0,
                    )
                    Timber.i("System installer $pkg restored via Shizuku HiddenApi")
                    restored = true
                } catch (t: Throwable) {
                    Timber.w(t, "HiddenApi failed, trying Shizuku shell")
                    val result = ShizukuShellExecutor.setEnabled(pkg, true)
                    if (result.isSuccess) {
                        Timber.i("System installer $pkg restored via Shizuku shell")
                        restored = true
                    }
                }
            }

            if (!restored) {
                allSucceeded = false
            }
        }

        return allSucceeded
    }

    /**
     * Revokes `REQUEST_INSTALL_PACKAGES` permission from all third-party apps on the device
     * using `appops set <pkg> REQUEST_INSTALL_PACKAGES ignore`.
     * Returns the count of affected packages.
     */
    suspend fun revokeOtherAppsInstallPermission(
        context: Context,
        isRoot: Boolean,
        isShizuku: Boolean,
    ): Int {
        val pm = context.packageManager
        val packages = pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        val targetPackages = mutableListOf<String>()

        for (info in packages) {
            if (info.packageName == context.packageName) continue
            val requested = info.requestedPermissions ?: continue
            if (Manifest.permission.REQUEST_INSTALL_PACKAGES in requested) {
                targetPackages.add(info.packageName)
            }
        }

        if (targetPackages.isEmpty()) return 0

        var revokedCount = 0
        for (pkg in targetPackages) {
            var success = false

            if (isRoot && Shell.isAppGrantedRoot() == true) {
                val cmd = "appops set $pkg REQUEST_INSTALL_PACKAGES ignore"
                val res = Shell.cmd(cmd).exec()
                success = res.isSuccess
            } else if (isShizuku && ShizukuShellExecutor.isReady()) {
                val res = ShizukuShellExecutor.setAppOp(pkg, "REQUEST_INSTALL_PACKAGES", "ignore")
                success = res.isSuccess
            }

            if (success) {
                revokedCount++
            }
        }

        Timber.i("Revoked REQUEST_INSTALL_PACKAGES from $revokedCount / ${targetPackages.size} apps")
        return revokedCount
    }
}
