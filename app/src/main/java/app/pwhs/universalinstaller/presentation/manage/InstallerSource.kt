@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
package app.pwhs.universalinstaller.presentation.manage


import android.content.Intent
import androidx.core.net.toUri

/**
 * Friendly description + deep-link for an app's known installer source. Returned only for
 * stores we can route the user back to; sideload / unknown installers fall through to null
 * because we have no canonical "view this app" URL for them.
 */
data class InstallerInfo(
    val displayName: String,
    val intent: Intent? = null,
    val packageName: String? = null,
)

/**
 * Map an installer package name → store name + optional listing intent.
 * Stores we can route the user back to return an intent.
 * Sideload / unknown installers return just the display name without an intent.
 */
fun resolveInstallerInfo(installerPackage: String?, packageName: String): InstallerInfo? {
    return when (installerPackage) {
        "com.android.vending" -> InstallerInfo(
            displayName = "Play Store",
            intent = Intent(
                Intent.ACTION_VIEW,
                "https://play.google.com/store/apps/details?id=$packageName".toUri(),
            ).setPackage("com.android.vending"),
            packageName = installerPackage,
        )
        "org.fdroid.fdroid",
        "org.fdroid.basic" -> InstallerInfo(
            displayName = "F-Droid",
            intent = Intent(
                Intent.ACTION_VIEW,
                "https://f-droid.org/packages/$packageName/".toUri(),
            ).setPackage(installerPackage),
            packageName = installerPackage,
        )
        "com.aurora.store" -> InstallerInfo(
            displayName = "Aurora Store",
            intent = Intent(
                Intent.ACTION_VIEW,
                "https://play.google.com/store/apps/details?id=$packageName".toUri(),
            ),
            packageName = installerPackage,
        )
        "com.sec.android.app.samsungapps" -> InstallerInfo(displayName = "Galaxy Store", packageName = installerPackage)
        "com.samsung.android.packageinstaller" -> InstallerInfo(displayName = "Samsung Package Installer", packageName = installerPackage)
        "com.miui.packageinstaller" -> InstallerInfo(displayName = "MIUI Package Installer", packageName = installerPackage)
        "com.xiaomi.mipicks" -> InstallerInfo(displayName = "GetApps", packageName = installerPackage)
        "com.huawei.appmarket" -> InstallerInfo(displayName = "AppGallery", packageName = installerPackage)
        "com.amazon.venezia" -> InstallerInfo(displayName = "Amazon Appstore", packageName = installerPackage)
        "com.heytap.market", "com.oplus.appdetail" -> InstallerInfo(displayName = "App Market", packageName = installerPackage)
        "com.android.chrome" -> InstallerInfo(displayName = "Chrome", packageName = installerPackage)
        "app.pwhs.universalinstaller" -> InstallerInfo(displayName = "Universal Installer", packageName = installerPackage)
        "app.pwhs.universalinstaller.debug" -> InstallerInfo(displayName = "Universal Installer (Debug)", packageName = installerPackage)
        "app.obtainium" -> InstallerInfo(displayName = "Obtainium", packageName = installerPackage)
        "com.android.packageinstaller", "com.google.android.packageinstaller" -> InstallerInfo(displayName = "Package Installer", packageName = installerPackage)
        "com.android.shell" -> InstallerInfo(displayName = "ADB (Shell)", packageName = installerPackage)
        "com.termux" -> InstallerInfo(displayName = "Termux", packageName = installerPackage)
        "com.google.android.apps.nbu.files", "com.android.documentsui", "com.marc.files" -> InstallerInfo(displayName = "File Manager", packageName = installerPackage)
        null -> null
        else -> InstallerInfo(displayName = installerPackage, packageName = installerPackage)
    }
}
