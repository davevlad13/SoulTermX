package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.control.narrates
import com.soultechnologies.soultermx.control.speaks
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Item 9: the one switch that stops the app talking.
 *
 * It may only ever remove sound and narration, never an answer: with it on he still gets the text
 * and the tool's own output. Both rules are top-level and pure so they are pinned here rather than
 * on the screen.
 */
class SilentModeTest {

    @Test
    fun `silent mode stops the speech even when he asked for it`() {
        assertTrue(speaks(asked = true, silent = false))
        assertFalse(speaks(asked = true, silent = true))
        assertFalse("nothing to say when he did not ask", speaks(asked = false, silent = false))
    }

    @Test
    fun `silent mode stops the narration and nothing else`() {
        assertTrue(narrates(narrateResults = true, silent = false, ready = true))
        assertFalse(narrates(narrateResults = true, silent = true, ready = true))
        assertFalse("no model, no narration", narrates(narrateResults = true, silent = false, ready = false))
        assertFalse("he switched narration off", narrates(narrateResults = false, silent = false, ready = true))
    }
}
