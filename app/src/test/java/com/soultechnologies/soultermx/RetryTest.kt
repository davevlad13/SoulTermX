package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.mind.Mind
import com.soultechnologies.soultermx.tools.ToolResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Item 2: which failures are worth one corrective attempt.
 *
 * A tool that ran and failed is the case the retry exists for: the model can pick a different tool
 * or different arguments. A tool that does not exist, is not wired, or is switched off in his
 * profile will fail the same way the second time, and asking again only burns a generation.
 */
class RetryTest {

    private fun failed(summary: String) = ToolResult(false, "failed", summary = summary)

    @Test
    fun `a tool that ran and failed is worth retrying`() {
        assertTrue(Mind.retryWorth(failed("exception")))
        assertTrue(Mind.retryWorth(failed("no such file")))
        assertTrue(Mind.retryWorth(failed("")))
    }

    @Test
    fun `a wiring problem is not`() {
        assertFalse(Mind.retryWorth(failed("unknown tool")))
        assertFalse(Mind.retryWorth(failed("not wired")))
        assertFalse(Mind.retryWorth(failed("tool disabled by profile")))
    }
}
