package app.pwhs.universalinstaller.presentation.setting.installer

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.net.toUri
import app.pwhs.universalinstaller.presentation.setting.security.util.SystemInstallerManager

data class ResolvedDefaultInstaller(
    val packageName: String,
    val appLabel: String,
)

/**
 * Resolves the app currently set as the default handler for APK files via standard
 * Android intent resolution (no Shizuku, Root, or hidden APIs).
 * Returns null when the system chooser is active or no single default is set.
 */
fun resolveCurrentDefaultInstaller(context: Context): ResolvedDefaultInstaller? {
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
    if (pkg.isNullOrBlank() || pkg == "android") return null
    val label = runCatching {
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info).toString().ifBlank { pkg }
    }.getOrDefault(pkg)
    return ResolvedDefaultInstaller(packageName = pkg, appLabel = label)
}

/**
 * Opens Android's App Info screen for the current default APK installer so the user
 * can clear or change defaults safely through the OS settings.
 */
fun openDefaultInstallerSystemSettings(context: Context) {
    val targetPackage = resolveCurrentDefaultInstaller(context)?.packageName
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
