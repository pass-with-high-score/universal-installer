package app.pwhs.universalinstaller.presentation.manage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InstallerSourceTest {

    @Test
    fun `resolveInstallerInfo returns null for null installer`() {
        assertNull(resolveInstallerInfo(null, "com.example.app"))
    }

    @Test
    fun `resolveInstallerInfo preserves packageName for known OEM stores and installers`() {
        val galaxy = resolveInstallerInfo("com.sec.android.app.samsungapps", "com.example.app")
        assertNotNull(galaxy)
        assertEquals("Galaxy Store", galaxy?.displayName)
        assertEquals("com.sec.android.app.samsungapps", galaxy?.packageName)
        assertNull(galaxy?.intent)

        val samsungPi = resolveInstallerInfo("com.samsung.android.packageinstaller", "com.example.app")
        assertNotNull(samsungPi)
        assertEquals("Samsung Package Installer", samsungPi?.displayName)
        assertEquals("com.samsung.android.packageinstaller", samsungPi?.packageName)
        assertNull(samsungPi?.intent)

        val miuiPi = resolveInstallerInfo("com.miui.packageinstaller", "com.example.app")
        assertNotNull(miuiPi)
        assertEquals("MIUI Package Installer", miuiPi?.displayName)
        assertEquals("com.miui.packageinstaller", miuiPi?.packageName)
    }

    @Test
    fun `resolveInstallerInfo preserves raw packageName for unknown installer`() {
        val unknown = resolveInstallerInfo("com.custom.store.installer", "com.example.app")
        assertNotNull(unknown)
        assertEquals("com.custom.store.installer", unknown?.displayName)
        assertEquals("com.custom.store.installer", unknown?.packageName)
        assertNull(unknown?.intent)
    }
}
