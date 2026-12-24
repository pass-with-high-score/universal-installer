package app.pwhs.universalinstaller.presentation.install.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyTargetSdkHintTest {

    @Test
    fun isLegacyTargetSdk_unknownZeroOrNegative_returnsFalse() {
        assertFalse(isLegacyTargetSdk(0))
        assertFalse(isLegacyTargetSdk(-1))
    }

    @Test
    fun isLegacyTargetSdk_oldApiUpTo22_returnsTrue() {
        assertTrue(isLegacyTargetSdk(1))
        assertTrue(isLegacyTargetSdk(16))
        assertTrue(isLegacyTargetSdk(22))
    }

    @Test
    fun isLegacyTargetSdk_api23AndNewer_returnsFalse() {
        assertFalse(isLegacyTargetSdk(23))
        assertFalse(isLegacyTargetSdk(34))
    }
}
