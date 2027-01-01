package app.pwhs.universalinstaller.presentation.setting.installer

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.net.toUri
import app.pwhs.universalinstaller.presentation.setting.security.util.SystemInstallerManager

sealed interface DefaultInstallerStatus {
    data object AlreadyDefault : DefaultInstallerStatus
    data class OtherAppDefault(val packageName: String, val appLabel: String) : DefaultInstallerStatus
    data object NoDefaultSet : DefaultInstallerStatus
}

/**
 * Resolves the app currently set as the default handler for APK files via standard
 * Android intent resolution (no Shizuku, Root, or hidden APIs).
 */
fun resolveDefaultInstallerStatus(context: Context): DefaultInstallerStatus {
    val probe = Intent(Intent.ACTION_VIEW).apply {
        addCategory(Intent.CATEGORY_DEFAULT)
        setDataAndType(
            "content://app.pwhs.universalinstaller.probe/test.apk".toUri(),
            "application/vnd.android.package-archive",
        )
    }
    val pm = context.packageManager
    val resolved = runCatching {
        pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
    }.getOrNull()
    val pkg = resolved?.activityInfo?.packageName
    if (pkg.isNullOrBlank() || pkg == "android") return DefaultInstallerStatus.NoDefaultSet
    if (pkg == context.packageName) return DefaultInstallerStatus.AlreadyDefault
    val label = runCatching {
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info).toString().ifBlank { pkg }
    }.getOrDefault(pkg)
    return DefaultInstallerStatus.OtherAppDefault(packageName = pkg, appLabel = label)
}

/**
 * Opens Android's App Info screen for [packageName] (or the system package installer if null)
 * so the user can clear or change defaults safely through the OS settings.
 */
fun openAppDetailsSettings(context: Context, packageName: String? = null) {
    val targetPackage = packageName
        ?: (resolveDefaultInstallerStatus(context) as? DefaultInstallerStatus.OtherAppDefault)?.packageName
        ?: SystemInstallerManager.findSystemPackageInstaller(context)

    val candidates = buildList {
        if (targetPackage != null) {
            add(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:$targetPackage".toUri(),
                ),
            )
        }
        add(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        add(Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS))
    }

    for (intent in candidates) {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // Try next fallback intent
        } catch (_: SecurityException) {
            // Try next fallback intent
        }
    }
}

fun openDefaultInstallerSystemSettings(context: Context) = openAppDetailsSettings(context, null)
