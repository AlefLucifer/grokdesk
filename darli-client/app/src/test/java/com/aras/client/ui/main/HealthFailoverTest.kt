package com.aras.client.ui.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthFailoverTest {
    @Test fun failoverRequiresOptInAndTwoConsecutiveFailures() {
        assertFalse(shouldStartFailover(enabled = false, consecutiveFailures = 2))
        assertFalse(shouldStartFailover(enabled = true, consecutiveFailures = 1))
        assertTrue(shouldStartFailover(enabled = true, consecutiveFailures = 2))
        assertTrue(shouldStartFailover(enabled = true, consecutiveFailures = 3))
    }

    @Test fun onlyPositiveFreshMeasurementsCanWin() {
        val delays = mapOf(
            "missing" to null,
            "zero" to 0L,
            "dead" to -1L,
            "slow" to 500L,
            "fast" to 80L,
        )
        assertEquals(
            "fast",
            fastestHealthyFailoverCandidate(
                listOf("missing", "zero", "dead", "slow", "fast"),
            ) { delays[it] },
        )
    }

    @Test fun staleHealthResponsesCannotCompleteANewerRequest() {
        assertTrue(isCurrentHealthResult("request-2", "server-a", "request-2", "server-a"))
        assertFalse(isCurrentHealthResult("request-2", "server-a", "request-1", "server-a"))
        assertFalse(isCurrentHealthResult("request-2", "server-a", "request-2", "server-b"))
        assertFalse(isCurrentHealthResult(null, "server-a", null, "server-a"))
        assertFalse(isCurrentHealthResult("request-2", null, "request-2", null))
    }

    @Test fun failoverRoundRetainsItsExcludedProfile() {
        val tracker = SmartConnectRoundTracker()
        val round = tracker.begin(
            groupId = "group",
            candidates = listOf("peer"),
            smartConnect = true,
            failover = true,
            excludedGuid = "failed",
        )!!
        assertTrue(round.failover)
        assertEquals("failed", round.excludedGuid)
    }

    @Test fun failedProfileIsExcludedAndDuplicatesAreIgnored() {
        val delays = mapOf("failed" to 1L, "peer-b" to 90L, "peer-a" to 40L)
        assertEquals(
            "peer-a",
            fastestHealthyFailoverCandidate(
                candidates = listOf("failed", "peer-b", "peer-a", "peer-a"),
                excludedGuid = "failed",
            ) { delays[it] },
        )
        assertNull(
            fastestHealthyFailoverCandidate(
                candidates = listOf("failed", "dead"),
                excludedGuid = "failed",
            ) { if (it == "dead") -1L else delays[it] },
        )
    }
}
