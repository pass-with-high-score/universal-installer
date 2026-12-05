package app.pwhs.universalinstaller.domain.certs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficialCertContributorTest {

    @Test
    fun `shouldContributeNow enforces 7-day throttle window`() {
        val now = 1_700_000_000_000L
        assertTrue(OfficialCertContributor.shouldContributeNow(0L, now))
        assertFalse(
            OfficialCertContributor.shouldContributeNow(
                lastContributedAtMillis = now - OfficialCertContributor.THROTTLE_INTERVAL_MS + 1_000L,
                nowMillis = now,
            ),
        )
        assertTrue(
            OfficialCertContributor.shouldContributeNow(
                lastContributedAtMillis = now - OfficialCertContributor.THROTTLE_INTERVAL_MS,
                nowMillis = now,
            ),
        )
    }

    @Test
    fun `sha256Hex formats signing cert digest in lowercase hex`() {
        assertEquals("", OfficialCertContributor.sha256Hex(byteArrayOf()))
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            OfficialCertContributor.sha256Hex("abc".toByteArray()),
        )
    }
}
