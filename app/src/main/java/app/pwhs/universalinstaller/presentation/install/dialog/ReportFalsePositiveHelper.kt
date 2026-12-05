package app.pwhs.universalinstaller.presentation.install.dialog

import android.content.Context
import android.os.Build
import app.pwhs.universalinstaller.R

internal val QUICK_REASON_RES_MALICIOUS = listOf(
    R.string.fp_preset_open_source,
    R.string.fp_preset_official_site,
    R.string.fp_preset_safe_mod,
    R.string.fp_preset_utility_tool,
)

internal val QUICK_REASON_RES_SUSPICIOUS = listOf(
    R.string.fp_preset_normal_permissions,
    R.string.fp_preset_open_source,
    R.string.fp_preset_official_site,
    R.string.fp_preset_safe_mod,
)

internal val QUICK_REASON_RES_SAFE = listOf(
    R.string.fn_preset_malware,
    R.string.fn_preset_adware,
    R.string.fn_preset_impersonation,
    R.string.fn_preset_permissions,
)

internal fun presetResToCategory(resId: Int): String = when (resId) {
    R.string.fp_preset_open_source -> "open_source"
    R.string.fp_preset_official_site -> "official_site"
    R.string.fp_preset_safe_mod -> "safe_mod"
    R.string.fp_preset_utility_tool -> "utility_tool"
    R.string.fp_preset_normal_permissions -> "normal_permissions"
    R.string.fn_preset_malware -> "malware"
    R.string.fn_preset_adware -> "adware"
    R.string.fn_preset_impersonation -> "impersonation"
    R.string.fn_preset_permissions -> "suspicious_permissions"
    else -> ""
}

internal fun resolveInstallSource(context: Context, packageName: String): String {
    if (packageName.isBlank()) return ""
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(packageName).installingPackageName.orEmpty()
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(packageName).orEmpty()
        }
    }.getOrDefault("")
}
