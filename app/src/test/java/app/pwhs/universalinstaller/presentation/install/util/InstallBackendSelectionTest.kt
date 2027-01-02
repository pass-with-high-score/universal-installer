package app.pwhs.universalinstaller.presentation.install.util

import app.pwhs.universalinstaller.domain.model.InstallBackend
import org.junit.Assert.assertEquals
import org.junit.Test

class InstallBackendSelectionTest {

    @Test
    fun `returns Default when privileged toggles are off`() {
        val result = InstallSessionManager.resolveConfiguredBackendName(
            useShizuku = false,
            useRoot = false,
            useDhizuku = false,
            useCustomAuthorizer = false,
            useMicroG = false,
        )
        assertEquals("Default", result)
    }

    @Test
    fun `respects priorityList ordering`() {
        val rootFirst = listOf(
            InstallBackend.ROOT,
            InstallBackend.SHIZUKU,
            InstallBackend.DEFAULT,
        )
        assertEquals(
            "Root",
            InstallSessionManager.resolveConfiguredBackendName(
                useShizuku = true,
                useRoot = true,
                useDhizuku = false,
                useCustomAuthorizer = false,
                useMicroG = false,
                priorityList = rootFirst,
            ),
        )
        val defaultFirst = listOf(
            InstallBackend.DEFAULT,
            InstallBackend.SHIZUKU,
            InstallBackend.ROOT,
        )
        assertEquals(
            "Default",
            InstallSessionManager.resolveConfiguredBackendName(
                useShizuku = true,
                useRoot = true,
                useDhizuku = false,
                useCustomAuthorizer = false,
                useMicroG = false,
                priorityList = defaultFirst,
            ),
        )
    }

    @Test
    fun `honors profile preferredBackend override`() {
        assertEquals(
            "Shizuku",
            InstallSessionManager.resolveConfiguredBackendName(
                useShizuku = false,
                useRoot = false,
                useDhizuku = false,
                useCustomAuthorizer = false,
                useMicroG = false,
                preferredBackend = "Shizuku",
            ),
        )
    }
}
