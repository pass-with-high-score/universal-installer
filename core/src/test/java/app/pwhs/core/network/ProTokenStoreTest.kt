package app.pwhs.core.network

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProTokenStoreTest {

    @Test
    fun awaitActiveSync_waitsUntilEndSync() = runBlocking {
        val gate = ProTokenStore.beginSync()
        var resumed = false
        val waiter = async {
            ProTokenStore.awaitActiveSync(timeoutMs = 2_000L)
            resumed = true
        }

        delay(40L)
        assertFalse("Waiter should stay suspended while sync is active", resumed)

        ProTokenStore.endSync(gate)
        waiter.await()
        assertTrue("Waiter should resume once sync finishes", resumed)
    }

    @Test
    fun awaitActiveSync_returnsCleanlyOnTimeout() = runBlocking {
        val gate = ProTokenStore.beginSync()
        try {
            val start = System.currentTimeMillis()
            ProTokenStore.awaitActiveSync(timeoutMs = 80L)
            val elapsed = System.currentTimeMillis() - start
            assertTrue("Expected timeout wait to return promptly, elapsed=${elapsed}ms", elapsed in 60L..1_000L)
        } finally {
            ProTokenStore.endSync(gate)
        }
    }

    @Test
    fun endSync_doesNotClearNewerSyncGate() = runBlocking {
        val firstGate = ProTokenStore.beginSync()
        val secondGate = ProTokenStore.beginSync()
        var resumed = false

        val waiter = async {
            ProTokenStore.awaitActiveSync(timeoutMs = 2_000L)
            resumed = true
        }

        ProTokenStore.endSync(firstGate)
        delay(40L)
        assertFalse("Completing stale gate must not clear newer active sync", resumed)

        ProTokenStore.endSync(secondGate)
        waiter.await()
        assertTrue("Waiter should resume once newer sync finishes", resumed)
    }

    @Test
    fun isTokenExpired_handlesDeviceClockAheadAndSyncedServerTime() {
        val expDec23_1530Utc = 1_798_039_855_259L // 2026-12-23T15:30:55Z
        val realDec23_1507Utc = expDec23_1530Utc - (23L * 60L * 1000L)
        val skewedDec24_1507Utc = realDec23_1507Utc + (24L * 60L * 60L * 1000L)

        // Device clock 24h ahead, server time not synced yet -> must NOT drop token locally
        assertFalse(
            ProTokenStore.isTokenExpired(
                expiresAt = expDec23_1530Utc,
                nowMillis = skewedDec24_1507Utc,
                hasSyncedServerTime = false,
            ),
        )

        // Synced server time is before expiry -> token is valid
        assertFalse(
            ProTokenStore.isTokenExpired(
                expiresAt = expDec23_1530Utc,
                nowMillis = realDec23_1507Utc,
                hasSyncedServerTime = true,
            ),
        )

        // Synced server time at or past expiry -> token is expired
        assertTrue(
            ProTokenStore.isTokenExpired(
                expiresAt = expDec23_1530Utc,
                nowMillis = expDec23_1530Utc,
                hasSyncedServerTime = true,
            ),
        )
    }
}
