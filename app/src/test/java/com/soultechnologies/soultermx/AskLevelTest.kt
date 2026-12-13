package com.soultechnologies.soultermx

import com.soultechnologies.soultermx.control.Control
import com.soultechnologies.soultermx.tools.CommandSafety
import com.soultechnologies.soultermx.tools.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Item 8: the ask-before-act levels.
 *
 * Level 0 is his rule and the shipped default, so it must ask for everything including a plain
 * read. The relaxed levels may only relax what they say they relax, and an unknown level asks:
 * a setting read wrong must never be the reason something ran unasked.
 *
 * The levels are `const val`s, so they are inlined here and this test needs no app context.
 */
class AskLevelTest {

    @Test
    fun `the shipped level asks for everything`() {
        assertEquals(0, Control.ASK_ALWAYS)
        for (v in Verdict.values()) assertTrue("$v must ask at level 0", CommandSafety.mustAsk(Control.ASK_ALWAYS, v))
    }

    @Test
    fun `the middle level asks only for what changes or sends`() {
        assertFalse(CommandSafety.mustAsk(Control.ASK_WRITES, Verdict.READ_ONLY))
        assertTrue(CommandSafety.mustAsk(Control.ASK_WRITES, Verdict.CHANGES))
        assertTrue(CommandSafety.mustAsk(Control.ASK_WRITES, Verdict.SENDS))
        assertTrue(CommandSafety.mustAsk(Control.ASK_WRITES, Verdict.UNKNOWN))
    }

    @Test
    fun `the last level runs without asking`() {
        for (v in Verdict.values()) assertFalse(CommandSafety.mustAsk(Control.ASK_NEVER, v))
    }

    @Test
    fun `an unknown level asks`() {
        for (v in Verdict.values()) {
            assertTrue(CommandSafety.mustAsk(99, v))
            assertTrue(CommandSafety.mustAsk(-1, v))
        }
    }

    @Test
    fun `the single-argument form still asks, which is what the old tests pin`() {
        for (v in Verdict.values()) assertTrue(CommandSafety.mustAsk(v))
    }
}
