package app.pwhs.universalinstaller.presentation.setting.security.util

import android.content.ComponentName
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

    private const val SYSTEM_UNINSTALLER_ACTIVITY = "com.android.packageinstaller.UninstallerActivity"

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
     * Checks if the system `UninstallerActivity` component inside any known system package
     * installer is currently disabled (e.g. left behind by the removed "Default uninstaller"
     * feature in older releases).
     */
    fun isSystemUninstallerComponentDisabled(context: Context): Boolean {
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
                val state = pm.getComponentEnabledSetting(ComponentName(pkg, SYSTEM_UNINSTALLER_ACTIVITY))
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
     * Re-enables any frozen system package installer (and its `UninstallerActivity` component)
     * on this device using Shizuku or Root.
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
            val pkgDisabled = try {
                val state = pm.getApplicationEnabledSetting(pkg)
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } catch (_: Throwable) {
                false
            }
            val uninstallerDisabled = try {
                val state = pm.getComponentEnabledSetting(ComponentName(pkg, SYSTEM_UNINSTALLER_ACTIVITY))
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            } catch (_: Throwable) {
                false
            }
            pkgDisabled || uninstallerDisabled
        }.ifEmpty {
            listOfNotNull(findSystemPackageInstaller(context))
        }

        if (targets.isEmpty()) return false

        var allSucceeded = true
        for (pkg in targets) {
            var restored = false
            val cmd = "pm enable --user 0 $pkg"
            val uninstallerCmd = "pm enable --user 0 $pkg/$SYSTEM_UNINSTALLER_ACTIVITY"

            if (isRoot && Shell.isAppGrantedRoot() == true) {
                val result = Shell.cmd(cmd).exec()
                Shell.cmd(uninstallerCmd).exec()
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
                    runCatching { ShizukuShellExecutor.setComponentEnabled(pkg, SYSTEM_UNINSTALLER_ACTIVITY, true) }
                    Timber.i("System installer $pkg restored via Shizuku HiddenApi")
                    restored = true
                } catch (t: Throwable) {
                    Timber.w(t, "HiddenApi failed, trying Shizuku shell")
                    val result = ShizukuShellExecutor.setEnabled(pkg, true)
                    runCatching { ShizukuShellExecutor.setComponentEnabled(pkg, SYSTEM_UNINSTALLER_ACTIVITY, true) }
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
}
