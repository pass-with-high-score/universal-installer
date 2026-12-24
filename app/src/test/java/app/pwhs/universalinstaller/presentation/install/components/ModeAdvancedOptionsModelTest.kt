package app.pwhs.universalinstaller.presentation.install.components

import app.pwhs.universalinstaller.presentation.setting.InstallMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeAdvancedOptionsModelTest {

    @Test
    fun capabilities_shizukuAndRoot_exposeAllPrivilegedOptionsAndDex2oat() {
        listOf(InstallMode.SHIZUKU, InstallMode.ROOT).forEach { mode ->
            val caps = resolveModeCapabilities(mode)
            assertTrue(caps.supportsInstallTarget)
            assertTrue(caps.supportsSpoofSource)
            assertTrue(caps.supportsAbiOverride)
            assertTrue(caps.supportsReplaceExisting)
            assertTrue(caps.supportsAllowTest)
            assertTrue(caps.supportsRequestDowngrade)
            assertTrue(caps.supportsGrantAllPermissions)
            assertTrue(caps.supportsBypassLowTargetSdk)
            assertTrue(caps.supportsAllowRestrictedPermissions)
            assertTrue(caps.supportsDontKillApp)
            assertTrue(caps.supportsDisableVerification)
            assertTrue(caps.supportsEnableRollback)
            assertTrue(caps.supportsRequestUpdateOwnership)
            assertTrue(caps.supportsDex2oat)
            assertFalse(caps.supportsCustomCommandPreview)
            assertTrue(caps.supportsAnyShellFlags)
        }
    }

    @Test
    fun capabilities_custom_showsCommandPreviewAndExcludesUnsupportedFlags() {
        val caps = resolveModeCapabilities(InstallMode.CUSTOM)
        assertTrue(caps.supportsCustomCommandPreview)
        assertTrue(caps.supportsInstallTarget)
        assertTrue(caps.supportsSpoofSource)
        assertTrue(caps.supportsAbiOverride)
        assertTrue(caps.supportsReplaceExisting)
        assertTrue(caps.supportsRequestDowngrade)
        assertFalse(caps.supportsAllowRestrictedPermissions)
        assertFalse(caps.supportsDex2oat)
        assertTrue(caps.supportsAnyShellFlags)
    }

    @Test
    fun capabilities_dhizuku_exposesOnlyRequestDowngrade() {
        val caps = resolveModeCapabilities(InstallMode.DHIZUKU)
        assertTrue(caps.supportsRequestDowngrade)
        assertFalse(caps.supportsInstallTarget)
        assertFalse(caps.supportsSpoofSource)
        assertFalse(caps.supportsAbiOverride)
        assertFalse(caps.supportsReplaceExisting)
        assertFalse(caps.supportsAllowTest)
        assertFalse(caps.supportsGrantAllPermissions)
        assertFalse(caps.supportsBypassLowTargetSdk)
        assertFalse(caps.supportsDex2oat)
        assertFalse(caps.supportsCustomCommandPreview)
    }

    @Test
    fun capabilities_defaultAndMicrog_hideAllPrivilegedOptions() {
        listOf(InstallMode.DEFAULT, InstallMode.MICROG).forEach { mode ->
            val caps = resolveModeCapabilities(mode)
            assertFalse(caps.supportsInstallTarget)
            assertFalse(caps.supportsSpoofSource)
            assertFalse(caps.supportsAbiOverride)
            assertFalse(caps.supportsAnyShellFlags)
            assertFalse(caps.supportsCustomCommandPreview)
        }
    }

    @Test
    fun activeSpecialFlagCount_countsOnlySupportedNonDefaultFlags() {
        val defaults = ModeAdvancedOptionsState()
        assertEquals(0, defaults.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.SHIZUKU)))
        assertEquals(0, defaults.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.DEFAULT)))

        val allOn = ModeAdvancedOptionsState(
            replaceExisting = false,
            requestDowngrade = true,
            grantAllPermissions = true,
            allowTest = true,
            bypassLowTargetSdk = true,
            allowRestrictedPermissions = true,
            dontKillApp = true,
            disableVerification = true,
            enableRollback = true,
            requestUpdateOwnership = true,
            dex2oatOptimization = true,
        )
        assertEquals(11, allOn.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.SHIZUKU)))
        assertEquals(11, allOn.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.ROOT)))
        assertEquals(9, allOn.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.CUSTOM)))
        assertEquals(1, allOn.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.DHIZUKU)))
        assertEquals(0, allOn.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.DEFAULT)))
        assertEquals(0, allOn.activeSpecialFlagCount(resolveModeCapabilities(InstallMode.MICROG)))
    }
}
