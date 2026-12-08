package com.soultechnologies.soultermx.tools

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Waits for the one tap. Split out from the mind so the expiry rule can be tested without a phone:
 * no answer inside the window counts as no, which is what makes an ignored card a cancel rather
 * than a command that fires when he is not looking.
 */
object TapGate {

    const val WINDOW_MS: Long = 180_000

    suspend fun await(decision: CompletableDeferred<Boolean>, windowMs: Long = WINDOW_MS): Boolean =
        withTimeoutOrNull(windowMs) { decision.await() } ?: false
}
