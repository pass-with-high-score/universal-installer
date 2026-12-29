package app.pwhs.updater.worker

import org.junit.Assert.assertEquals
import org.junit.Test

class PeriodicUpdateCheckWorkerTest {

    @Test
    fun `parseIntervalHours defaults to 12 when null or invalid`() {
        assertEquals(12L, PeriodicUpdateCheckWorker.parseIntervalHours(null))
        assertEquals(12L, PeriodicUpdateCheckWorker.parseIntervalHours(""))
        assertEquals(12L, PeriodicUpdateCheckWorker.parseIntervalHours("invalid"))
    }

    @Test
    fun `parseIntervalHours preserves valid numeric intervals including disabled 0`() {
        assertEquals(0L, PeriodicUpdateCheckWorker.parseIntervalHours("0"))
        assertEquals(6L, PeriodicUpdateCheckWorker.parseIntervalHours("6"))
        assertEquals(24L, PeriodicUpdateCheckWorker.parseIntervalHours("24"))
        assertEquals(48L, PeriodicUpdateCheckWorker.parseIntervalHours("48"))
    }
}
