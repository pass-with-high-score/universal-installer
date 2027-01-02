package app.pwhs.universalinstaller.presentation.install

import app.pwhs.universalinstaller.presentation.install.controller.InstallHistoryRecorder
import org.junit.Assert.assertEquals
import org.junit.Test
import ru.solrudev.ackpine.installer.InstallFailure

class InstallErrorHelperTest {

    @Test
    fun `sdkToAndroidVersion maps known SDK versions correctly`() {
        assertEquals("13", InstallErrorHelper.sdkToAndroidVersion(33))
        assertEquals("14", InstallErrorHelper.sdkToAndroidVersion(34))
        assertEquals("15", InstallErrorHelper.sdkToAndroidVersion(35))
        assertEquals("16", InstallErrorHelper.sdkToAndroidVersion(36))
        assertEquals("17", InstallErrorHelper.sdkToAndroidVersion(37))
        assertEquals("12", InstallErrorHelper.sdkToAndroidVersion(31))
        assertEquals("11", InstallErrorHelper.sdkToAndroidVersion(30))
        assertEquals("10", InstallErrorHelper.sdkToAndroidVersion(29))
        assertEquals("9", InstallErrorHelper.sdkToAndroidVersion(28))
        assertEquals("8.0", InstallErrorHelper.sdkToAndroidVersion(26))
        assertEquals("7.0", InstallErrorHelper.sdkToAndroidVersion(24))
    }

    @Test
    fun `sdkToAndroidVersion falls back to sdk int string for unknown version`() {
        assertEquals("99", InstallErrorHelper.sdkToAndroidVersion(99))
    }

    @Test
    fun `failureKey returns expected stable strings`() {
        assertEquals("incompatible", InstallErrorHelper.failureKey(InstallFailure.Incompatible("test")))
        assertEquals("conflict", InstallErrorHelper.failureKey(InstallFailure.Conflict("test")))
        assertEquals("aborted", InstallErrorHelper.failureKey(InstallFailure.Aborted("test")))
        assertEquals("blocked", InstallErrorHelper.failureKey(InstallFailure.Blocked("test")))
        assertEquals("invalid", InstallErrorHelper.failureKey(InstallFailure.Invalid("test")))
        assertEquals("storage", InstallErrorHelper.failureKey(InstallFailure.Storage("test")))
        assertEquals("timeout", InstallErrorHelper.failureKey(InstallFailure.Timeout("test")))
        assertEquals("generic", InstallErrorHelper.failureKey(InstallFailure.Generic("test")))
    }

    @Test
    fun `isNoCertificatesMessage detects certificate errors correctly`() {
        org.junit.Assert.assertTrue(InstallErrorHelper.isNoCertificatesMessage("INSTALL_PARSE_FAILED_NO_CERTIFICATES"))
        org.junit.Assert.assertTrue(InstallErrorHelper.isNoCertificatesMessage("Package has no certificates"))
        org.junit.Assert.assertFalse(InstallErrorHelper.isNoCertificatesMessage("INSTALL_FAILED_INSUFFICIENT_STORAGE"))
    }

    @Test
    fun `isMissingSplitMessage detects split errors correctly`() {
        org.junit.Assert.assertTrue(InstallErrorHelper.isMissingSplitMessage("INSTALL_FAILED_MISSING_SPLIT: missing split config.arm64"))
        org.junit.Assert.assertFalse(InstallErrorHelper.isMissingSplitMessage("INSTALL_FAILED_VERSION_DOWNGRADE"))
    }

    @Test
    fun `isSecurityMessage detects security exceptions correctly`() {
        org.junit.Assert.assertTrue(InstallErrorHelper.isSecurityMessage("java.lang.SecurityException: Session does not belong to uid"))
        org.junit.Assert.assertTrue(InstallErrorHelper.isSecurityMessage("STATUS_FAILURE_SECURITY"))
        org.junit.Assert.assertFalse(InstallErrorHelper.isSecurityMessage("INSTALL_FAILED_ABORTED"))
    }

    @Test
    fun `shouldSuggestShizuku returns true for system and security errors`() {
        org.junit.Assert.assertTrue(InstallErrorHelper.shouldSuggestShizuku("SecurityException: User 0 cannot install"))
        org.junit.Assert.assertTrue(InstallErrorHelper.shouldSuggestShizuku("INSTALL_FAILED_INTERNAL_ERROR"))
        org.junit.Assert.assertTrue(InstallErrorHelper.shouldSuggestShizuku("STATUS_FAILURE_SECURITY"))
        org.junit.Assert.assertTrue(InstallErrorHelper.shouldSuggestShizuku("INSTALL_FAILED_HYPEROS_ISOLATION_VIOLATION"))
        org.junit.Assert.assertTrue(InstallErrorHelper.shouldSuggestShizuku("ColorOS isolation restriction"))
        org.junit.Assert.assertFalse(InstallErrorHelper.shouldSuggestShizuku("INSTALL_FAILED_INSUFFICIENT_STORAGE"))
    }

    @Test
    fun `isIsolationViolationMessage detects HyperOS and ColorOS restrictions`() {
        org.junit.Assert.assertTrue(InstallErrorHelper.isIsolationViolationMessage("INSTALL_FAILED_HYPEROS_ISOLATION_VIOLATION"))
        org.junit.Assert.assertTrue(InstallErrorHelper.isIsolationViolationMessage("coloros isolation"))
        org.junit.Assert.assertFalse(InstallErrorHelper.isIsolationViolationMessage("INSTALL_FAILED_VERSION_DOWNGRADE"))
    }

    @Test
    fun `extractErrorCode detects hyperos isolation violation`() {
        val failure = InstallFailure.Generic("INSTALL_FAILED_HYPEROS_ISOLATION_VIOLATION: commit failed")
        assertEquals("INSTALL_FAILED_HYPEROS_ISOLATION_VIOLATION", InstallErrorHelper.extractErrorCode(failure))
    }

    @Test
    fun `isMiuiSuspect flags generic incompatible failures but allows genuine ABI and SDK mismatches`() {
        org.junit.Assert.assertTrue(InstallErrorHelper.isMiuiSuspect(InstallFailure.Incompatible("INSTALL_FAILED_INCOMPATIBLE")))
        org.junit.Assert.assertTrue(InstallErrorHelper.isMiuiSuspect(InstallFailure.Incompatible("INSTALL_FAILED_USER_RESTRICTED")))
        org.junit.Assert.assertFalse(InstallErrorHelper.isMiuiSuspect(InstallFailure.Incompatible("INSTALL_FAILED_CPU_ABI_INCOMPATIBLE")))
        org.junit.Assert.assertFalse(InstallErrorHelper.isMiuiSuspect(InstallFailure.Incompatible("Requires newer SDK version 35")))
    }

    @Test
    fun `isInsufficientStorageMessage detects allocate and ENOSPC errors`() {
        val allocMsg = "Failed to allocate 5440033 because only 0 allocatable"
        val enospcMsg = "write failed: ENOSPC (No space left on device)"
        org.junit.Assert.assertTrue(InstallErrorHelper.isInsufficientStorageMessage(allocMsg))
        org.junit.Assert.assertTrue(InstallErrorHelper.isInsufficientStorageMessage(enospcMsg))
        org.junit.Assert.assertFalse(InstallErrorHelper.isInsufficientStorageMessage("INSTALL_FAILED_ABORTED"))

        val allocFailure = InstallFailure.Generic(allocMsg)
        val enospcFailure = InstallFailure.Generic(enospcMsg)
        assertEquals("storage", InstallErrorHelper.failureKey(allocFailure))
        assertEquals("storage", InstallErrorHelper.failureKey(enospcFailure))
        assertEquals("INSTALL_FAILED_INSUFFICIENT_STORAGE", InstallErrorHelper.extractErrorCode(allocFailure))
        assertEquals("INSTALL_FAILED_INSUFFICIENT_STORAGE", InstallErrorHelper.extractErrorCode(enospcFailure))
        assertEquals("INSTALL_FAILED_INSUFFICIENT_STORAGE", InstallErrorClassifier.extractErrorCodeFromMessage(allocMsg))
        assertEquals("INSTALL_FAILED_INSUFFICIENT_STORAGE", InstallErrorClassifier.extractErrorCodeFromMessage(enospcMsg))
        org.junit.Assert.assertFalse(InstallErrorHelper.isMiuiSuspect(allocFailure))
        org.junit.Assert.assertFalse(InstallErrorHelper.isMiuiSuspect(enospcFailure))
    }

    @Test
    fun `user restricted failures classify as blocked and permission denied instead of incompatible`() {
        val raw = "INSTALL_FAILED_USER_RESTRICTED: Install canceled by user"
        val incompatible = InstallFailure.Incompatible(raw)
        val blocked = InstallFailure.Blocked(raw)
        val exceptional = InstallFailure.Exceptional(RuntimeException(raw))

        org.junit.Assert.assertTrue(InstallErrorHelper.isUserRestrictedMessage(raw))
        org.junit.Assert.assertTrue(InstallErrorHelper.isUserRestrictedFailure(incompatible))
        org.junit.Assert.assertTrue(InstallErrorHelper.isUserRestrictedFailure(blocked))
        org.junit.Assert.assertTrue(InstallErrorHelper.isUserRestrictedFailure(exceptional))
        org.junit.Assert.assertFalse(InstallErrorHelper.isUserRestrictedMessage("INSTALL_FAILED_CPU_ABI_INCOMPATIBLE"))
        org.junit.Assert.assertFalse(InstallErrorHelper.isUserRestrictedFailure(InstallFailure.Aborted("Cancelled")))

        org.junit.Assert.assertTrue(InstallErrorHelper.isMiuiSuspect(incompatible))
        org.junit.Assert.assertTrue(InstallErrorHelper.isMiuiSuspectMessage(raw))
        org.junit.Assert.assertFalse(InstallErrorHelper.isMiuiSuspectMessage("INSTALL_FAILED_CPU_ABI_INCOMPATIBLE"))

        assertEquals("blocked", InstallErrorHelper.failureKey(incompatible))
        assertEquals("INSTALL_FAILED_USER_RESTRICTED", InstallErrorHelper.extractErrorCode(incompatible))
        assertEquals("permission_denied", InstallErrorHelper.classifyErrorType(incompatible))
        assertEquals("INSTALL_FAILED_USER_RESTRICTED", InstallErrorClassifier.extractErrorCodeFromMessage(raw))

        val shellEx = RuntimeException("pm install-commit failed: Failure [$raw]")
        val classified = InstallHistoryRecorder.classifyException(shellEx)
        assertEquals("INSTALL_FAILED_USER_RESTRICTED", classified.errorCode)
        assertEquals("permission_denied", classified.errorType)
        assertEquals("user_restricted", classified.errorReason)
    }

    @Test
    fun `test only failures classify distinctly and are not miui suspect`() {
        val raw = "INSTALL_FAILED_TEST_ONLY: failed to install test-only APK"
        val generic = InstallFailure.Generic(raw)
        val exceptional = InstallFailure.Exceptional(RuntimeException(raw))

        org.junit.Assert.assertTrue(InstallErrorHelper.isTestOnlyMessage(raw))
        org.junit.Assert.assertTrue(InstallErrorHelper.isTestOnlyFailure(generic))
        org.junit.Assert.assertTrue(InstallErrorHelper.isTestOnlyFailure(exceptional))
        org.junit.Assert.assertFalse(InstallErrorHelper.isTestOnlyMessage("INSTALL_FAILED_USER_RESTRICTED"))

        org.junit.Assert.assertFalse(InstallErrorHelper.isMiuiSuspect(generic))
        org.junit.Assert.assertFalse(InstallErrorHelper.isMiuiSuspectMessage(raw))

        assertEquals("test_only", InstallErrorHelper.failureKey(generic))
        assertEquals("INSTALL_FAILED_TEST_ONLY", InstallErrorHelper.extractErrorCode(generic))
        assertEquals("test_only", InstallErrorHelper.classifyErrorType(generic))
        assertEquals("INSTALL_FAILED_TEST_ONLY", InstallErrorClassifier.extractErrorCodeFromMessage(raw))

        val classified = InstallHistoryRecorder.classifyException(RuntimeException("Failure [$raw]"))
        assertEquals("INSTALL_FAILED_TEST_ONLY", classified.errorCode)
        assertEquals("test_only", classified.errorType)
        assertEquals("test_only", classified.errorReason)
    }
}
