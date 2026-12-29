package com.aras.client.ui.main

/** The policy is deliberately small and deterministic; Android/native code stays outside it. */
internal fun shouldStartFailover(
    enabled: Boolean,
    consecutiveFailures: Int,
    threshold: Int = 2,
): Boolean = enabled && consecutiveFailures >= threshold

/**
 * Pick the fastest positively measured peer. A missing, zero, or negative result is
 * not health evidence and can never win over a measured server.
 */
/** Only the exact request and captured profile may complete a health check. */
internal fun isCurrentHealthResult(
    expectedRequestId: String?,
    expectedServerGuid: String?,
    actualRequestId: String?,
    actualServerGuid: String?,
): Boolean = expectedRequestId != null && expectedServerGuid != null &&
    actualRequestId == expectedRequestId && actualServerGuid == expectedServerGuid

internal fun fastestHealthyFailoverCandidate(
    candidates: List<String>,
    excludedGuid: String? = null,
    delayOf: (String) -> Long?,
): String? = candidates.asSequence()
    .filter { it != excludedGuid }
    .distinct()
    .mapNotNull { guid -> delayOf(guid)?.takeIf { it > 0L }?.let { guid to it } }
    .minByOrNull { it.second }
    ?.first
