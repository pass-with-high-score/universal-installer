package app.pwhs.universalinstaller.presentation.setting.security.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemInstallerManagerTest {

    @Test
    fun isProtectedSystemInstaller_blocksKnownOemAndAospInstallers() {
        val protectedPackages = listOf(
            "com.google.android.packageinstaller",
            "com.android.packageinstaller",
            "com.samsung.android.packageinstaller",
            "com.miui.packageinstaller",
            "com.oplus.appdetail",
            "com.coloros.appdetail",
            "com.vivo.appinstaller",
            "com.huawei.appmarket.packageinstaller",
        )
        protectedPackages.forEach { pkg ->
            assertTrue("Expected $pkg to be protected", SystemInstallerManager.isProtectedSystemInstaller(pkg))
        }
    }

    @Test
    fun isProtectedSystemInstaller_allowsRegularApps() {
        assertFalse(SystemInstallerManager.isProtectedSystemInstaller("com.example.app"))
        assertFalse(SystemInstallerManager.isProtectedSystemInstaller("org.fdroid.fdroid"))
        assertFalse(SystemInstallerManager.isProtectedSystemInstaller(""))
    }

    @Test
    fun systemInstallerPackages_containsSamsungAndGoogleAndAosp() {
        assertTrue("com.samsung.android.packageinstaller" in SystemInstallerManager.SYSTEM_INSTALLER_PACKAGES)
        assertTrue("com.google.android.packageinstaller" in SystemInstallerManager.SYSTEM_INSTALLER_PACKAGES)
        assertTrue("com.android.packageinstaller" in SystemInstallerManager.SYSTEM_INSTALLER_PACKAGES)
    }
}
