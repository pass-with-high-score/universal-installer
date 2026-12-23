package app.pwhs.universalinstaller.update

import org.junit.Assert.assertEquals
import org.junit.Test

class InAppUpdatePolicyTest {

    private val dayMs = 24L * 60L * 60L * 1000L
    private val now = 100L * dayMs

    @Test
    fun disabledFlag_returnsNone() {
        val decision = InAppUpdatePolicy.decide(
            enabled = false,
            configuredMode = "flexible",
            updatePriority = 5,
            stalenessDays = 30,
            minStalenessDaysForImmediate = 14,
            flexibleAllowed = true,
            immediateAllowed = true,
            lastDismissedAtMs = 0L,
            cooldownDays = 3,
            nowMs = now,
        )
        assertEquals(InAppUpdateDecision.NONE, decision)
    }

    @Test
    fun defaultFlexible_returnsFlexibleWhenOutsideCooldown() {
        val decision = InAppUpdatePolicy.decide(
            enabled = true,
            configuredMode = "flexible",
            updatePriority = 2,
            stalenessDays = 3,
            minStalenessDaysForImmediate = 14,
            flexibleAllowed = true,
            immediateAllowed = true,
            lastDismissedAtMs = now - 4L * dayMs,
            cooldownDays = 3,
            nowMs = now,
        )
        assertEquals(InAppUpdateDecision.FLEXIBLE, decision)
    }

    @Test
    fun flexibleDismissedWithinCooldown_returnsNone() {
        val decision = InAppUpdatePolicy.decide(
            enabled = true,
            configuredMode = "flexible",
            updatePriority = 2,
            stalenessDays = 3,
            minStalenessDaysForImmediate = 14,
            flexibleAllowed = true,
            immediateAllowed = true,
            lastDismissedAtMs = now - 2L * dayMs,
            cooldownDays = 3,
            nowMs = now,
        )
        assertEquals(InAppUpdateDecision.NONE, decision)
    }

    @Test
    fun remoteConfigImmediateMode_bypassesCooldown() {
        val decision = InAppUpdatePolicy.decide(
            enabled = true,
            configuredMode = "immediate",
            updatePriority = 0,
            stalenessDays = 0,
            minStalenessDaysForImmediate = 14,
            flexibleAllowed = true,
            immediateAllowed = true,
            lastDismissedAtMs = now - dayMs,
            cooldownDays = 3,
            nowMs = now,
        )
        assertEquals(InAppUpdateDecision.IMMEDIATE, decision)
    }

    @Test
    fun highPriorityOrStaleUpdate_escalatesToImmediate() {
        val highPriority = InAppUpdatePolicy.decide(
            enabled = true,
            configuredMode = "flexible",
            updatePriority = 4,
            stalenessDays = 1,
            minStalenessDaysForImmediate = 14,
            flexibleAllowed = true,
            immediateAllowed = true,
            lastDismissedAtMs = now - dayMs,
            cooldownDays = 3,
            nowMs = now,
        )
        assertEquals(InAppUpdateDecision.IMMEDIATE, highPriority)

        val stale = InAppUpdatePolicy.decide(
            enabled = true,
            configuredMode = "flexible",
            updatePriority = 1,
            stalenessDays = 14,
            minStalenessDaysForImmediate = 14,
            flexibleAllowed = true,
            immediateAllowed = true,
            lastDismissedAtMs = now - dayMs,
            cooldownDays = 3,
            nowMs = now,
        )
        assertEquals(InAppUpdateDecision.IMMEDIATE, stale)
    }
}
