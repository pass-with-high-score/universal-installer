package app.pwhs.universalinstaller.presentation.install.controller

import android.os.Build
import androidx.datastore.preferences.core.preferencesOf
import app.pwhs.universalinstaller.presentation.setting.PreferencesKeys
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuShellRoutingTest {

    @Test
    fun noAbiAndNoShellFlags_returnsFalse() {
        assertFalse(
            ShizukuShellInstaller.requiresShellInstall(
                abiOverride = null,
                prefs = preferencesOf(),
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            ),
        )
        assertFalse(
            ShizukuShellInstaller.requiresShellInstall(
                abiOverride = "",
                prefs = null,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            ),
        )
    }

    @Test
    fun validAbiOverride_returnsTrue() {
        assertTrue(
            ShizukuShellInstaller.requiresShellInstall(
                abiOverride = "arm64-v8a",
                prefs = preferencesOf(),
                sdkInt = Build.VERSION_CODES.P,
            ),
        )
    }

    @Test
    fun dontKillApp_returnsTrue() {
        assertTrue(
            ShizukuShellInstaller.requiresShellInstall(
                abiOverride = null,
                prefs = preferencesOf(PreferencesKeys.SHIZUKU_DONT_KILL_APP to true),
                sdkInt = Build.VERSION_CODES.P,
            ),
        )
    }

    @Test
    fun disableVerification_respectsApi29() {
        val prefs = preferencesOf(PreferencesKeys.SHIZUKU_DISABLE_VERIFICATION to true)
        assertTrue(ShizukuShellInstaller.requiresShellInstall(null, prefs, sdkInt = Build.VERSION_CODES.Q))
        assertFalse(ShizukuShellInstaller.requiresShellInstall(null, prefs, sdkInt = Build.VERSION_CODES.P))
    }

    @Test
    fun enableRollback_respectsApi29() {
        val prefs = preferencesOf(PreferencesKeys.SHIZUKU_ENABLE_ROLLBACK to true)
        assertTrue(ShizukuShellInstaller.requiresShellInstall(null, prefs, sdkInt = Build.VERSION_CODES.Q))
        assertFalse(ShizukuShellInstaller.requiresShellInstall(null, prefs, sdkInt = Build.VERSION_CODES.P))
    }

    @Test
    fun requestUpdateOwnership_respectsApi34() {
        val prefs = preferencesOf(PreferencesKeys.SHIZUKU_REQUEST_UPDATE_OWNERSHIP to true)
        assertTrue(
            ShizukuShellInstaller.requiresShellInstall(
                null,
                prefs,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
            ),
        )
        assertFalse(
            ShizukuShellInstaller.requiresShellInstall(
                null,
                prefs,
                sdkInt = Build.VERSION_CODES.TIRAMISU,
            ),
        )
    }
}
