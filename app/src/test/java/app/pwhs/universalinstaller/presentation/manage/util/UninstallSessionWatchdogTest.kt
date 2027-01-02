package app.pwhs.universalinstaller.presentation.manage.util

import app.pwhs.universalinstaller.util.CustomShellExecutor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UninstallSessionWatchdogTest {

    @Test
    fun buildCustomUninstallCommand_formatsExpectedFlags() {
        assertEquals(
            "pm uninstall --user 0 com.example.app",
            UninstallSessionWatchdog.buildCustomUninstallCommand(
                packageName = "com.example.app",
                keepData = false,
                allUsers = false,
            ),
        )
        assertEquals(
            "pm uninstall -k --user 0 com.example.app",
            UninstallSessionWatchdog.buildCustomUninstallCommand(
                packageName = "com.example.app",
                keepData = true,
                allUsers = false,
            ),
        )
        assertEquals(
            "pm uninstall com.example.app",
            UninstallSessionWatchdog.buildCustomUninstallCommand(
                packageName = "com.example.app",
                keepData = false,
                allUsers = true,
            ),
        )
        assertEquals(
            "pm uninstall -k com.example.app",
            UninstallSessionWatchdog.buildCustomUninstallCommand(
                packageName = "com.example.app",
                keepData = true,
                allUsers = true,
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun buildCustomUninstallCommand_rejectsInjectionPackageName() {
        UninstallSessionWatchdog.buildCustomUninstallCommand(
            packageName = "com.example.app; rm -rf /",
            keepData = false,
            allUsers = false,
        )
    }

    @Test
    fun isCustomUninstallSuccess_checksExitCodeAndSuccessToken() {
        assertTrue(
            UninstallSessionWatchdog.isCustomUninstallSuccess(
                CustomShellExecutor.Result(code = 0, out = listOf("Success"), err = emptyList())
            )
        )
        assertFalse(
            UninstallSessionWatchdog.isCustomUninstallSuccess(
                CustomShellExecutor.Result(code = 0, out = listOf("Failure [DELETE_FAILED_INTERNAL_ERROR]"), err = emptyList())
            )
        )
        assertFalse(
            UninstallSessionWatchdog.isCustomUninstallSuccess(
                CustomShellExecutor.Result(code = 0, out = emptyList(), err = emptyList())
            )
        )
        assertFalse(
            UninstallSessionWatchdog.isCustomUninstallSuccess(
                CustomShellExecutor.Result(code = 1, out = listOf("Success"), err = listOf("Permission denied"))
            )
        )
    }
}
