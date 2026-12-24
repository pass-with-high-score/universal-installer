package app.pwhs.universalinstaller.presentation.install.controller

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallStallWatchdogTest {

    @Test
    fun isPrivilegedMethod_matchesShizukuAndRootOnly() {
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("shizuku"))
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("Shizuku"))
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("root"))
        assertTrue(InstallStallWatchdog.isPrivilegedMethod("ROOT"))
        assertFalse(InstallStallWatchdog.isPrivilegedMethod("default"))
        assertFalse(InstallStallWatchdog.isPrivilegedMethod("dhizuku"))
        assertFalse(InstallStallWatchdog.isPrivilegedMethod("microg"))
    }

    @Test
    fun shouldSuggestDisableVerification_onlyWhenPrivilegedAndDisabled() {
        assertTrue(InstallStallWatchdog.shouldSuggestDisableVerification("shizuku", false))
        assertTrue(InstallStallWatchdog.shouldSuggestDisableVerification("root", false))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("shizuku", true))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("root", true))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("default", false))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("dhizuku", false))
        assertFalse(InstallStallWatchdog.shouldSuggestDisableVerification("microg", false))
    }

    @Test
    fun launchWatchdog_firesAfterTimeout() = runBlocking {
        var fired = 0
        val job = InstallStallWatchdog.launchWatchdog(this, timeoutMs = 30L) {
            fired++
        }

        job.join()
        assertEquals(1, fired)
        assertTrue(job.isCompleted)
    }

    @Test
    fun launchWatchdog_cancelledBeforeTimeout_neverFires() = runBlocking {
        var fired = 0
        val job = InstallStallWatchdog.launchWatchdog(this, timeoutMs = 150L) {
            fired++
        }

        delay(20L)
        job.cancelAndJoin()
        delay(180L)
        assertEquals(0, fired)
    }
}
